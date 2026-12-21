package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.TossChargeFailReason;
import hmmbl.pe.pea.exception.AutoChargeException;
import hmmbl.pe.pea.service.PEAAutoChargeAlimtalkSender;
import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.vo.PEAAutoChargeReq;
import hmmbl.pe.pea.vo.PEAAutoChargeVO;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 토스 결제 실패 code → 실패 사유 변환과, 매칭되는 사유일 때만 실패 알림톡을 보내는지 확인. */
public class PEAAutoChargeFailAlimtalkTest {

    /** 보낸 알림톡을 모아 두는 가짜 발송기. */
    private static class RecordingSender implements PEAAutoChargeAlimtalkSender {
        final List<String> sent = new ArrayList<>();
        boolean throwOnSend = false;

        @Override
        public void sendAutoChargeFail(String mcustNo, TossChargeFailReason reason, int chargeAmt) throws Exception {
            if (throwOnSend) {
                throw new IllegalStateException("알림톡 서버 오류");
            }
            sent.add(mcustNo + "/" + reason + "/" + chargeAmt);
        }
    }

    // ===== 토스 code → 실패 사유 =====

    @Test
    void 토스_code_가_기획서_실패사유로_변환된다() {
        assertEquals(TossChargeFailReason.BALANCE_SHORTAGE, TossChargeFailReason.fromTossCode("REJECT_ACCOUNT_PAYMENT"));
        assertEquals(TossChargeFailReason.BANK_MAINTENANCE, TossChargeFailReason.fromTossCode("FAILED_SYSTEM_CHECK_TIME"));

        assertEquals(TossChargeFailReason.WITHDRAW_LIMIT_EXCEEDED, TossChargeFailReason.fromTossCode("EXCEED_OPEN_BANKING_ONE_TIME_LIMIT"));
        assertEquals(TossChargeFailReason.WITHDRAW_LIMIT_EXCEEDED, TossChargeFailReason.fromTossCode("EXCEED_MAX_ONE_TIME_WITHDRAW_AMOUNT"));
        assertEquals(TossChargeFailReason.WITHDRAW_LIMIT_EXCEEDED, TossChargeFailReason.fromTossCode("EXCEED_MAX_ONE_DAY_WITHDRAW_AMOUNT"));

        assertEquals(TossChargeFailReason.ACCOUNT_STATUS_ABNORMAL, TossChargeFailReason.fromTossCode("INVALID_STOPPED_ACCOUNT"));
        assertEquals(TossChargeFailReason.ACCOUNT_STATUS_ABNORMAL, TossChargeFailReason.fromTossCode("RESTRICTED_TRANSFER_ACCOUNT"));
        assertEquals(TossChargeFailReason.ACCOUNT_STATUS_ABNORMAL, TossChargeFailReason.fromTossCode("INVALID_ACCOUNT_INFO_RE_REGISTER"));
        assertEquals(TossChargeFailReason.ACCOUNT_STATUS_ABNORMAL, TossChargeFailReason.fromTossCode("INVALID_LEGAL_REGISTERED_ACCOUNT"));

        assertEquals(TossChargeFailReason.BALANCE_SHORTAGE, TossChargeFailReason.fromTossCode(" REJECT_ACCOUNT_PAYMENT ")); // 앞뒤 공백은 무시
    }

    @Test
    void 매칭되지_않는_토스_code_는_기본값() {
        TossChargeFailReason defaultReason = TossChargeFailReason.TOSS_ERROR_DEFAULT;
        assertEquals(defaultReason, TossChargeFailReason.fromTossCode("CONN_ERROR"));                   // 결제 승인 타임아웃은 토스 code 가 아니라 통신 예외로만 쓴다
        assertEquals("결제 승인 타임아웃(서버 통신간 데이터 유실)", TossChargeFailReason.PAYMENT_TIMEOUT.getLabel());
        assertEquals(defaultReason, TossChargeFailReason.fromTossCode("REJECT_CARD_PAYMENT"));          // 카드 한도 - 기획서 실패사유에 없음
        assertEquals(defaultReason, TossChargeFailReason.fromTossCode("INVALID_REQUEST"));              // 요청값 오류
        assertEquals(defaultReason, TossChargeFailReason.fromTossCode("FAILED_INTERNAL_SYSTEM_PROCESSING")); // 토스 서버 오류
        assertEquals(defaultReason, TossChargeFailReason.fromTossCode("reject_account_payment"));       // 대소문자 구분
        assertEquals(defaultReason, TossChargeFailReason.fromTossCode(""));
        assertEquals(defaultReason, TossChargeFailReason.fromTossCode(null));
    }

    @Test
    void 기본값만_토스_code_가_들어간_메시지이고_알림톡_대상이_아니다() {
        assertEquals("토스 결제 오류 : REJECT_CARD_PAYMENT", TossChargeFailReason.TOSS_ERROR_DEFAULT.toMessage("REJECT_CARD_PAYMENT"));
        assertEquals("연동 계좌 잔액 부족", TossChargeFailReason.BALANCE_SHORTAGE.toMessage("REJECT_ACCOUNT_PAYMENT")); // 다른 사유는 code 를 붙이지 않는다
        assertTrue(TossChargeFailReason.PAYMENT_TIMEOUT.isNotifiable());
        assertTrue(!TossChargeFailReason.TOSS_ERROR_DEFAULT.isNotifiable());
    }

    // ===== 예외 메시지 (buildTossFailMessage) =====

    @Test
    void 매칭되는_code_는_실패사유_문구_아니면_토스결제오류_code() {
        PEAAutoChargeServiceImpl service = new PEAAutoChargeServiceImpl(null, null);

        assertEquals("연동 계좌 잔액 부족", service.buildTossFailMessage("REJECT_ACCOUNT_PAYMENT", 403));
        assertEquals("시스템 점검(은행점검)", service.buildTossFailMessage("FAILED_SYSTEM_CHECK_TIME", 500));
        assertEquals("오픈뱅킹/출금 한도 초과", service.buildTossFailMessage("EXCEED_MAX_ONE_TIME_WITHDRAW_AMOUNT", 400));
        assertEquals("계좌상태이상(해지/사고/휴면)", service.buildTossFailMessage("INVALID_STOPPED_ACCOUNT", 400));

        assertEquals("토스 결제 오류 : REJECT_CARD_PAYMENT", service.buildTossFailMessage("REJECT_CARD_PAYMENT", 403));
        assertEquals("토스 결제 오류 : INVALID_REQUEST", service.buildTossFailMessage("INVALID_REQUEST", 400));
        assertEquals("토스 결제 오류 : HTTP 502", service.buildTossFailMessage(null, 502));   // code 가 없으면 HTTP 상태
        assertEquals("토스 결제 오류 : HTTP 502", service.buildTossFailMessage("  ", 502));
    }

    // ===== notifyAutoChargeFail =====

    @Test
    void 매칭되는_사유면_알림톡을_보낸다() {
        RecordingSender sender = new RecordingSender();
        PEAAutoChargeServiceImpl service = new PEAAutoChargeServiceImpl(null, null);
        service.alimtalkSender = sender;

        service.notifyAutoChargeFail("TEST0001", 30000, "REJECT_ACCOUNT_PAYMENT");

        assertEquals(Collections.singletonList("TEST0001/BALANCE_SHORTAGE/30000"), sender.sent);
    }

    @Test
    void 매칭되지_않는_code_이면_알림톡을_보내지_않는다() {
        RecordingSender sender = new RecordingSender();
        PEAAutoChargeServiceImpl service = new PEAAutoChargeServiceImpl(null, null);
        service.alimtalkSender = sender;

        service.notifyAutoChargeFail("TEST0001", 30000, "REJECT_CARD_PAYMENT");
        service.notifyAutoChargeFail("TEST0001", 30000, null);

        assertTrue(sender.sent.isEmpty());
    }

    @Test
    void 알림톡_발송이_실패해도_예외를_던지지_않고_발송기가_없어도_된다() {
        RecordingSender sender = new RecordingSender();
        sender.throwOnSend = true;
        PEAAutoChargeServiceImpl service = new PEAAutoChargeServiceImpl(null, null);
        service.alimtalkSender = sender;

        service.notifyAutoChargeFail("TEST0001", 30000, "REJECT_ACCOUNT_PAYMENT"); // 던지지 않는다

        service.alimtalkSender = null;
        service.notifyAutoChargeFail("TEST0001", 30000, "REJECT_ACCOUNT_PAYMENT"); // 발송기가 없어도 던지지 않는다
    }

    // ===== 토스 결제 호출이 실패했을 때 실제로 알림톡까지 가는지 (requestAutoCharge 전체 흐름) =====

    private PEAAutoChargeServiceImpl serviceWithTossFailure(String tossCode, RecordingSender sender) {
        return serviceWithToss(tossCode, null, sender);
    }

    /** connError 가 있으면 토스 응답을 못 받은 것처럼 postJson 이 그 AutoChargeException 을 던진다. 없으면 403 + tossCode 응답. */
    private PEAAutoChargeServiceImpl serviceWithToss(String tossCode, RuntimeException connError, RecordingSender sender) {
        PEAAutoChargeVO acnt = new PEAAutoChargeVO();
        acnt.setMcustNo("TEST0001");
        acnt.setAcntSeq(7);
        acnt.setBillKey("billkey-1");
        acnt.setCustKey("custkey-1");
        PEAAutoChargeDAO dao = (PEAAutoChargeDAO) Proxy.newProxyInstance(
                PEAAutoChargeDAO.class.getClassLoader(), new Class<?>[]{PEAAutoChargeDAO.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "selectBillingKey":
                            return Collections.singletonList(acnt);
                        case "selectAvlbPnt":
                            return 500000;
                        case "selectAutoChrgReqDtl":
                            return autoChrgOn();   // 자동충전 설정(AUTO_CHRG_YN='Y') 고객
                        default:
                            return null;
                    }
                });
        PEAAutoChargeServiceImpl service = new PEAAutoChargeServiceImpl(dao, null) {
            @Override
            String getTossSecretKey() {
                return "dummy-secret";
            }

            @Override
            JSONObject postJson(String urlStr, String secretKey, JSONObject requestBody) {
                if (connError != null) {
                    throw connError;
                }
                JSONObject res = new JSONObject();
                res.put("statusCode", 403);
                res.put("code", tossCode);
                res.put("message", "토스 거절");
                return res;
            }
        };
        service.alimtalkSender = sender;
        return service;
    }

    private static hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO autoChrgOn() {
        hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO vo = new hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO();
        vo.setAutoChrgYn("Y");
        return vo;
    }

    private PEAAutoChargeReq.Charge charge() {
        PEAAutoChargeReq.Charge c = new PEAAutoChargeReq.Charge();
        c.setMcustNo("TEST0001");
        c.setChargeAmt(30000);
        return c;
    }

    @Test
    void 토스가_잔액부족으로_거절하면_예외와_함께_잔액부족_알림톡을_보낸다() {
        RecordingSender sender = new RecordingSender();
        PEAAutoChargeServiceImpl service = serviceWithTossFailure("REJECT_ACCOUNT_PAYMENT", sender);

        Exception e = assertThrows(Exception.class, () -> service.requestAutoCharge(charge()));

        assertEquals(Collections.singletonList("TEST0001/BALANCE_SHORTAGE/30000"), sender.sent);
        assertTrue(e.getMessage().contains("연동 계좌 잔액 부족"));   // "토스 빌링 결제에 실패했습니다." 대신 사유 문구
    }

    @Test
    void 토스가_매칭되지_않는_사유로_거절하면_알림톡은_없고_예외만_난다() {
        RecordingSender sender = new RecordingSender();
        PEAAutoChargeServiceImpl service = serviceWithTossFailure("REJECT_CARD_PAYMENT", sender);

        Exception e = assertThrows(Exception.class, () -> service.requestAutoCharge(charge()));

        assertTrue(sender.sent.isEmpty());
        assertTrue(e.getMessage().contains("토스 결제 오류 : REJECT_CARD_PAYMENT"));
    }

    @Test
    void 토스_통신이_끊기면_결제승인_타임아웃_알림톡을_보내고_CONN_ERROR_코드는_유지한다() {
        RecordingSender sender = new RecordingSender();
        AutoChargeException connError = new AutoChargeException("CONN_ERROR", "토스 서버와 통신 중 오류가 발생했습니다. (timed out)");
        PEAAutoChargeServiceImpl service = serviceWithToss(null, connError, sender);

        AutoChargeException e = assertThrows(AutoChargeException.class, () -> service.requestAutoCharge(charge()));

        assertEquals(Collections.singletonList("TEST0001/PAYMENT_TIMEOUT/30000"), sender.sent);
        assertEquals("CONN_ERROR", e.getErrCd());                                  // 난수 테이블 RESP_CD 등 기존 코드는 그대로
        assertTrue(e.getMessage().contains("결제 승인 타임아웃(서버 통신간 데이터 유실)"));
    }

    @Test
    void CONN_ERROR_가_아닌_AutoChargeException_은_타임아웃_알림톡을_보내지_않는다() {
        RecordingSender sender = new RecordingSender();
        AutoChargeException other = new AutoChargeException("SOMETHING_ELSE", "다른 오류");
        PEAAutoChargeServiceImpl service = serviceWithToss(null, other, sender);

        assertThrows(AutoChargeException.class, () -> service.requestAutoCharge(charge()));

        assertTrue(sender.sent.isEmpty());
    }

    @Test
    void 잔액부족_거절은_응답코드_1255_를_준다() {
        for (String tossCode : new String[]{"REJECT_ACCOUNT_PAYMENT", "REJECT_ACCOUNT_PAYMENT2"}) {
            PEAAutoChargeServiceImpl service = serviceWithTossFailure(tossCode, new RecordingSender());

            AutoChargeException e = assertThrows(AutoChargeException.class, () -> service.requestAutoCharge(charge()));

            assertEquals("1255", e.getErrCd());
        }
    }

    @Test
    void 응답코드가_없는_거절은_BILLING_FAILED_를_유지한다() {
        PEAAutoChargeServiceImpl service = serviceWithTossFailure("REJECT_CARD_PAYMENT", new RecordingSender());

        AutoChargeException e = assertThrows(AutoChargeException.class, () -> service.requestAutoCharge(charge()));

        assertEquals("BILLING_FAILED", e.getErrCd());
    }
}
