package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.exception.AutoChargeException;
import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.service.dao.PEAOtcDAO;
import hmmbl.pe.pea.vo.PEAAutoChargeReq;
import hmmbl.pe.pea.vo.PEAAutoChargeVO;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 충전계좌 삭제: 토스 빌링키 삭제 → (성공하면) DB 논리삭제 + BILL_KEY NULL. 토스 호출과 이력 적재 자리는 오버라이드해서 값만 확인한다. */
public class PEADeleteChrgAcntTest {

    /** 호출 순서(토스 삭제 / DB 삭제)와 이력 값을 모아 두는 곳. */
    private final List<String> order = new ArrayList<>();
    private final List<Map<String, Object>> successHis = new ArrayList<>();
    private final List<Map<String, Object>> failHis = new ArrayList<>();
    private String tossUrl;

    private PEAAutoChargeVO account(String billKey, String autoChrgUseYn, String rsvChrgUseYn) {
        PEAAutoChargeVO account = new PEAAutoChargeVO();
        account.setMcustNo("TEST0001");
        account.setAcntSeq(1);
        account.setBillKey(billKey);
        account.setAutoChrgUseYn(autoChrgUseYn);
        account.setRsvChrgUseYn(rsvChrgUseYn);
        return account;
    }

    private PEAAutoChargeServiceImpl service(PEAAutoChargeVO account, JSONObject tossResponse, Exception tossError) {
        PEAAutoChargeDAO dao = (PEAAutoChargeDAO) Proxy.newProxyInstance(
                PEAAutoChargeDAO.class.getClassLoader(), new Class<?>[]{PEAAutoChargeDAO.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "selectChrgAcntList":
                            PEAAutoChargeVO filter = (PEAAutoChargeVO) args[0];
                            return filter.getAcntSeq() == null ? Collections.emptyList() : Collections.singletonList(account);
                        case "deleteChrgAcnt":
                            order.add("db-delete");
                            return 1;
                        default:
                            return null;
                    }
                });
        PEAOtcDAO otcDao = (PEAOtcDAO) Proxy.newProxyInstance(
                PEAOtcDAO.class.getClassLoader(), new Class<?>[]{PEAOtcDAO.class}, (proxy, method, args) -> null);

        return new PEAAutoChargeServiceImpl(dao, otcDao) {
            @Override
            String getTossSecretKey() {
                return "test-secret";
            }

            @Override
            JSONObject deleteJson(String urlStr, String secretKey) throws Exception {
                order.add("toss-delete");
                tossUrl = urlStr;
                if (tossError != null) {
                    throw tossError;
                }
                return tossResponse;
            }

            @Override
            void saveTossBillingKeyDeleteSuccessHis(PEAAutoChargeVO acnt, int statusCode) {
                Map<String, Object> his = new HashMap<>();
                his.put("mcustNo", acnt.getMcustNo());
                his.put("acntSeq", acnt.getAcntSeq());
                his.put("statusCode", statusCode);
                successHis.add(his);
            }

            @Override
            void saveTossBillingKeyDeleteFailHis(PEAAutoChargeVO acnt, Integer statusCode, String code, String message) {
                Map<String, Object> his = new HashMap<>();
                his.put("mcustNo", acnt.getMcustNo());
                his.put("statusCode", statusCode);
                his.put("code", code);
                his.put("message", message);
                failHis.add(his);
            }
        };
    }

    private JSONObject res(int statusCode, String code, String message) {
        JSONObject res = new JSONObject();
        res.put("statusCode", statusCode);
        if (code != null) {
            res.put("code", code);
        }
        if (message != null) {
            res.put("message", message);
        }
        return res;
    }

    private PEAAutoChargeReq.ChrgAcntDelete deleteReq() {
        PEAAutoChargeReq.ChrgAcntDelete req = new PEAAutoChargeReq.ChrgAcntDelete();
        req.setMcustNo("TEST0001");
        req.setAcntSeq(1);
        return req;
    }

    @Test
    void 토스_삭제가_성공하면_성공이력을_남기고_그_다음에_DB를_논리삭제한다() throws Exception {
        service(account("BILLKEY-1", "N", "N"), res(200, null, null), null).deleteChrgAcnt(deleteReq());

        assertEquals(List.of("toss-delete", "db-delete"), order);   // 토스가 먼저, DB 는 그 다음
        assertTrue(tossUrl.endsWith("/v1/billing/BILLKEY-1"), tossUrl);
        assertEquals(1, successHis.size());
        assertEquals(200, successHis.get(0).get("statusCode"));
        assertEquals(0, failHis.size());
    }

    @Test
    void 토스에서_이미_삭제된_빌링키면_삭제_성공으로_처리하고_DB를_논리삭제한다() throws Exception {
        PEAAutoChargeServiceImpl svc = service(account("BILLKEY-1", "N", "N"),
                res(400, "ALREADY_REMOVED_BILLING_KEY", "이미 삭제된 빌링키입니다."), null);

        svc.deleteChrgAcnt(deleteReq());   // 예외 없이 끝난다

        assertEquals(List.of("toss-delete", "db-delete"), order);   // 토스 삭제 다음에 DB 정리까지 진행
        assertEquals(1, successHis.size());                         // 삭제된 것으로 보고 성공 이력
        assertEquals(400, successHis.get(0).get("statusCode"));
        assertEquals(0, failHis.size());
    }

    @Test
    void 이미_삭제됨_code_가_아닌_400은_계속_실패로_본다() {
        PEAAutoChargeServiceImpl svc = service(account("BILLKEY-1", "N", "N"),
                res(400, "INVALID_REQUEST", "잘못된 요청입니다."), null);

        assertThrows(IllegalStateException.class, () -> svc.deleteChrgAcnt(deleteReq()));

        assertEquals(List.of("toss-delete"), order);   // DB 는 건드리지 않는다
        assertEquals(1, failHis.size());
        assertEquals(0, successHis.size());
    }

    @Test
    void 토스_삭제가_실패하면_code_message_statusCode를_실패이력에_남기고_DB는_건드리지_않는다() {
        PEAAutoChargeServiceImpl svc = service(account("BILLKEY-1", "N", "N"),
                res(404, "NOT_FOUND_BILLING_KEY", "존재하지 않는 빌링키입니다."), null);

        assertThrows(IllegalStateException.class, () -> svc.deleteChrgAcnt(deleteReq()));

        assertEquals(List.of("toss-delete"), order);   // DB 삭제(BILL_KEY NULL)는 실행되지 않는다 → 재시도 가능
        assertEquals(1, failHis.size());
        assertEquals(404, failHis.get(0).get("statusCode"));
        assertEquals("NOT_FOUND_BILLING_KEY", failHis.get(0).get("code"));
        assertEquals("존재하지 않는 빌링키입니다.", failHis.get(0).get("message"));
        assertEquals(0, successHis.size());
    }

    @Test
    void 토스_통신_오류도_실패이력을_남기고_DB는_건드리지_않는다() {
        PEAAutoChargeServiceImpl svc = service(account("BILLKEY-1", "N", "N"), null,
                new AutoChargeException("CONN_ERROR", "토스 서버와 통신 중 오류가 발생했습니다."));

        assertThrows(AutoChargeException.class, () -> svc.deleteChrgAcnt(deleteReq()));

        assertEquals(List.of("toss-delete"), order);
        assertNull(failHis.get(0).get("statusCode"));            // 토스 응답이 없으니 상태코드 없음
        assertEquals("CONN_ERROR", failHis.get(0).get("code"));
    }

    @Test
    void 빌링키가_없는_계좌는_토스를_호출하지_않고_DB만_삭제한다() throws Exception {
        service(account(null, "N", "N"), null, null).deleteChrgAcnt(deleteReq());

        assertEquals(List.of("db-delete"), order);
        assertEquals(0, successHis.size() + failHis.size());
    }

    @Test
    void 자동충전_예약충전에_쓰는_계좌는_토스도_DB도_건드리지_않는다() {
        assertThrows(IllegalStateException.class,
                () -> service(account("BILLKEY-1", "Y", "N"), res(200, null, null), null).deleteChrgAcnt(deleteReq()));
        assertThrows(IllegalStateException.class,
                () -> service(account("BILLKEY-1", "N", "Y"), res(200, null, null), null).deleteChrgAcnt(deleteReq()));

        assertFalse(order.contains("toss-delete"), order.toString());
        assertFalse(order.contains("db-delete"), order.toString());
    }
}
