package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.service.dao.PEAOtcDAO;
import hmmbl.pe.pea.vo.PEAAutoChargeReq;
import hmmbl.pe.pea.vo.PEAAutoChargeVO;
import hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;

import javax.servlet.http.HttpServletRequest;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 예약충전 구분 플래그(rsvChrgYn): 계좌목록 조회와 계좌 등록 시 자동충전 1/2순위 밀어내기 여부.
 */
public class PEAChrgAcntRsvFlagTest {

    /** DAO 호출 기록용 stub. */
    private static class DaoStub {
        final List<String> calls = new ArrayList<>();
        final AtomicReference<PEAAutoChargeVO> lastListFilter = new AtomicReference<>();
        final AtomicReference<PEAAutoChrgReqDtlVO> updatedDtl = new AtomicReference<>();
        PEAAutoChrgReqDtlVO existingDtl;   // selectAutoChrgReqDtl 이 돌려줄 값 (null=자동충전 신청내역 없음)

        final PEAAutoChargeDAO dao = (PEAAutoChargeDAO) Proxy.newProxyInstance(
                PEAAutoChargeDAO.class.getClassLoader(), new Class<?>[]{PEAAutoChargeDAO.class},
                (proxy, method, args) -> {
                    calls.add(method.getName());
                    switch (method.getName()) {
                        case "selectChrgAcntList":
                            lastListFilter.set((PEAAutoChargeVO) args[0]);
                            return Collections.emptyList();
                        case "selectMaxAcntSeq": {
                            Map<String, Object> max = new HashMap<>();
                            max.put("ACNT_SEQ", new BigDecimal(1));
                            return max;
                        }
                        case "selectAutoChrgReqDtl":
                            return existingDtl;
                        case "updateAutoChrgReqDtl":
                            updatedDtl.set((PEAAutoChrgReqDtlVO) args[0]);
                            return 1;
                        default:
                            return null;
                    }
                });
    }

    /** 토스 호출(시크릿키, 빌링키 발급 HTTP)만 가짜로 바꾼 서비스. */
    private PEAAutoChargeServiceImpl service(DaoStub stub) {
        PEAOtcDAO otcDao = (PEAOtcDAO) Proxy.newProxyInstance(
                PEAOtcDAO.class.getClassLoader(), new Class<?>[]{PEAOtcDAO.class}, (proxy, method, args) -> null);

        return new PEAAutoChargeServiceImpl(stub.dao, otcDao) {
            @Override
            String getTossSecretKey() {
                return "test-secret";
            }

            @Override
            JSONObject postJson(String urlStr, String secretKey, JSONObject requestBody) {
                JSONObject transfer = new JSONObject();
                transfer.put("bankCode", "020");
                transfer.put("bankName", "우리은행");
                transfer.put("bankAccountNumber", "1002****7392");
                JSONArray transfers = new JSONArray();
                transfers.add(transfer);

                JSONObject res = new JSONObject();
                res.put("statusCode", 200);
                res.put("billingKey", "BILLKEY");
                res.put("transfers", transfers);
                return res;
            }
        };
    }

    private HttpServletRequest request() {
        return (HttpServletRequest) Proxy.newProxyInstance(
                HttpServletRequest.class.getClassLoader(), new Class<?>[]{HttpServletRequest.class},
                (proxy, method, args) -> "getRemoteAddr".equals(method.getName()) ? "127.0.0.1" : null);
    }

    private PEAAutoChargeReq.BillingAuthIssue issueReq(String rsvChrgYn) {
        PEAAutoChargeReq.BillingAuthIssue req = new PEAAutoChargeReq.BillingAuthIssue();
        req.setMcustNo("TEST0001");
        req.setAuthKey("AUTH");
        req.setCustomerKey("CUST");
        req.setPayMethod("TRANSFER");
        req.setRsvChrgYn(rsvChrgYn);
        return req;
    }

    private PEAAutoChargeReq.ChrgAcntInquiry listReq(String rsvChrgYn) {
        PEAAutoChargeReq.ChrgAcntInquiry req = new PEAAutoChargeReq.ChrgAcntInquiry();
        req.setMcustNo("TEST0001");
        req.setRsvChrgYn(rsvChrgYn);
        return req;
    }

    // ── 목록 ──

    @Test
    void 계좌목록_조회는_목록구분_플래그를_쿼리_조건으로_넘긴다() throws Exception {
        DaoStub stub = new DaoStub();

        service(stub).getChrgAcntList(listReq("Y"));
        assertEquals("Y", stub.lastListFilter.get().getRsvChrgYn());
        assertEquals("TEST0001", stub.lastListFilter.get().getMcustNo());

        service(stub).getChrgAcntList(listReq(null));   // 미입력 = 기존 자동충전 계좌목록
        assertEquals(null, stub.lastListFilter.get().getRsvChrgYn());
    }

    // ── 등록 ──

    @Test
    void 예약충전_화면에서_등록하면_계좌만_저장하고_자동충전_순위는_건드리지_않는다() throws Exception {
        DaoStub stub = new DaoStub();
        stub.existingDtl = new PEAAutoChrgReqDtlVO();
        stub.existingDtl.setPty1AcntSeq(1);
        stub.existingDtl.setAutoChrgYn("Y");

        service(stub).issueBillingKey(issueReq("Y"), request());

        assertTrue(stub.calls.contains("insertChrgAcnt"), stub.calls.toString());
        assertFalse(stub.calls.contains("selectAutoChrgReqDtl"), stub.calls.toString());
        assertFalse(stub.calls.contains("updateAutoChrgReqDtl"), stub.calls.toString());
        assertFalse(stub.calls.contains("insertAutoChrgReqDtl"), stub.calls.toString());
    }

    @Test
    void 자동충전_화면에서_등록하면_기존처럼_새_계좌가_1순위_기존_1순위는_2순위로_밀린다() throws Exception {
        for (String flag : new String[]{null, "N"}) {
            DaoStub stub = new DaoStub();
            stub.existingDtl = new PEAAutoChrgReqDtlVO();
            stub.existingDtl.setPty1AcntSeq(1);
            stub.existingDtl.setAutoChrgYn("Y");

            service(stub).issueBillingKey(issueReq(flag), request());

            assertTrue(stub.calls.contains("insertChrgAcnt"), stub.calls.toString());
            assertEquals(2, stub.updatedDtl.get().getPty1AcntSeq(), "새 계좌(max+1=2)가 1순위, flag=" + flag);
            assertEquals(1, stub.updatedDtl.get().getPty2AcntSeq(), "기존 1순위가 2순위로, flag=" + flag);
        }
    }

    @Test
    void 자동충전_신청내역이_없는_첫_등록도_예약충전_화면이면_신청내역을_만들지_않는다() throws Exception {
        DaoStub stub = new DaoStub();   // existingDtl = null

        service(stub).issueBillingKey(issueReq("Y"), request());
        assertFalse(stub.calls.contains("insertAutoChrgReqDtl"), stub.calls.toString());

        DaoStub autoStub = new DaoStub();
        service(autoStub).issueBillingKey(issueReq(null), request());
        assertTrue(autoStub.calls.contains("insertAutoChrgReqDtl"), autoStub.calls.toString());
    }
}
