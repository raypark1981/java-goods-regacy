package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.service.dao.PEAOtcDAO;
import hmmbl.pe.pea.vo.PEAAutoChargeReq;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;

import javax.servlet.http.HttpServletRequest;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 토스 빌링키 발급 이력(성공/실패)에 남기는 값 규칙 확인. 이력 INSERT 자리(saveTossBillingKeyHis)는 오버라이드해서 값만 받아 본다. */
public class PEAIssueBillingKeyHisTest {

    private final List<Map<String, Object>> savedHis = new ArrayList<>();
    private final List<String> daoCalls = new ArrayList<>();

    private PEAAutoChargeServiceImpl service(JSONObject tossResponse) {
        PEAAutoChargeDAO dao = (PEAAutoChargeDAO) Proxy.newProxyInstance(
                PEAAutoChargeDAO.class.getClassLoader(), new Class<?>[]{PEAAutoChargeDAO.class},
                (proxy, method, args) -> {
                    daoCalls.add(method.getName());
                    return null;
                });
        PEAOtcDAO otcDao = (PEAOtcDAO) Proxy.newProxyInstance(
                PEAOtcDAO.class.getClassLoader(), new Class<?>[]{PEAOtcDAO.class}, (proxy, method, args) -> null);

        return new PEAAutoChargeServiceImpl(dao, otcDao) {
            @Override
            String getTossSecretKey() {
                return "test-secret";
            }

            @Override
            JSONObject postJson(String urlStr, String secretKey, JSONObject requestBody) {
                return tossResponse;
            }

            @Override
            void saveTossBillingKeyHis(Map<String, Object> hisMap) {
                savedHis.add(hisMap);
            }
        };
    }

    private JSONObject okResponse() {
        JSONObject transfer = new JSONObject();
        transfer.put("bankCode", "020");
        transfer.put("bankName", "우리은행");
        transfer.put("bankAccountNumber", "1002****7392");
        JSONArray transfers = new JSONArray();
        transfers.add(transfer);

        JSONObject res = new JSONObject();
        res.put("statusCode", 200);
        res.put("billingKey", "SECRET-BILLING-KEY");
        res.put("transfers", transfers);
        return res;
    }

    private JSONObject errorResponse(String code, String message) {
        JSONObject res = new JSONObject();
        res.put("statusCode", 400);
        res.put("code", code);
        res.put("message", message);
        return res;
    }

    private HttpServletRequest request() {
        return (HttpServletRequest) Proxy.newProxyInstance(
                HttpServletRequest.class.getClassLoader(), new Class<?>[]{HttpServletRequest.class},
                (proxy, method, args) -> "getRemoteAddr".equals(method.getName()) ? "127.0.0.1" : null);
    }

    private PEAAutoChargeReq.BillingAuthIssue issueReq() {
        PEAAutoChargeReq.BillingAuthIssue req = new PEAAutoChargeReq.BillingAuthIssue();
        req.setMcustNo("TEST0001");
        req.setAuthKey("AUTH");
        req.setCustomerKey("CUST");
        req.setPayMethod("TRANSFER");
        return req;
    }

    @Test
    void 발급_성공이면_RESP_CD는_statusCode_RESP_MSG는_성공문구_은행코드와_인증승인구분05가_남는다() throws Exception {
        service(okResponse()).issueBillingKey(issueReq(), request());

        assertEquals(1, savedHis.size());
        Map<String, Object> his = savedHis.get(0);
        assertEquals("TEST0001", his.get("mcustNo"));
        assertEquals("200", his.get("respCd"));
        assertEquals("빌링키 발급 성공", his.get("respMsg"));
        assertEquals("020", his.get("acntTrsfBankCd"));
        assertEquals("05", his.get("certAprvlGbcd"));
        // 빌링키는 이력에 넣지 않는다 (예전에는 RESP_CD 에 빌링키가 들어갔다)
        assertFalse(his.values().contains("SECRET-BILLING-KEY"), his.toString());
    }

    @Test
    void 발급_실패면_예외를_던지기_전에_토스_에러객체의_code_message가_이력으로_남는다() {
        PEAAutoChargeServiceImpl svc = service(errorResponse("INVALID_AUTH_KEY", "유효하지 않은 인증 키입니다."));

        assertThrows(IllegalStateException.class, () -> svc.issueBillingKey(issueReq(), request()));

        assertEquals(1, savedHis.size());
        Map<String, Object> his = savedHis.get(0);
        assertEquals("INVALID_AUTH_KEY", his.get("respCd"));
        assertEquals("유효하지 않은 인증 키입니다.", his.get("respMsg"));
        assertNull(his.get("acntTrsfBankCd"));
        assertEquals("05", his.get("certAprvlGbcd"));
        // 실패하면 계좌는 등록되지 않는다
        assertFalse(daoCalls.contains("insertChrgAcnt"), daoCalls.toString());
    }

    @Test
    void 에러객체에_code가_없으면_HTTP_상태코드를_RESP_CD로_쓴다() {
        PEAAutoChargeServiceImpl svc = service(errorResponse(null, "알 수 없는 오류"));

        assertThrows(IllegalStateException.class, () -> svc.issueBillingKey(issueReq(), request()));

        assertEquals("400", savedHis.get(0).get("respCd"));
        assertTrue(savedHis.get(0).get("respMsg").toString().contains("알 수 없는 오류"));
    }
}
