package hmmbl.pe.pea.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import hmmbl.pe.pea.vo.PEAAutoChargeReq;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** [테스트 전용] body 의 tossTestCode 를 받아서 토스 헤더로 보내는 규칙 확인. */
public class PEAAutoChargeTossTestCodeTest {

    private final PEAAutoChargeServiceImpl service = new PEAAutoChargeServiceImpl(null, null);

    @Test
    void body_에_넣은_tossTestCode_는_받고_JsonIgnore_필드는_무시한다() throws Exception {
        String json = "{\"mcustNo\":\"TEST0001\",\"chargeAmt\":3000,"
                + "\"tossTestCode\":\"REJECT_ACCOUNT_PAYMENT\",\"customerName\":\"해커\",\"stlmKey\":\"HACK\"}";

        PEAAutoChargeReq.Charge reqVO = new ObjectMapper().readValue(json, PEAAutoChargeReq.Charge.class);

        assertEquals("REJECT_ACCOUNT_PAYMENT", reqVO.getTossTestCode()); // 스웨거에서만 숨기고 body 로는 받는다
        assertNull(reqVO.getCustomerName());                             // @JsonIgnore 필드는 body 에 넣어도 무시된다
        assertNull(reqVO.getStlmKey());
    }

    @Test
    void 테스트키이고_값이_있을_때만_헤더용_코드를_돌려준다() {
        assertEquals("REJECT_ACCOUNT_PAYMENT", service.resolveTossTestCode("test_sk_abc", " REJECT_ACCOUNT_PAYMENT "));
        assertNull(service.resolveTossTestCode("test_sk_abc", null));
        assertNull(service.resolveTossTestCode("test_sk_abc", "  "));
        assertNull(service.resolveTossTestCode("live_sk_abc", "REJECT_ACCOUNT_PAYMENT")); // 실제 키면 붙이지 않는다
        assertNull(service.resolveTossTestCode(null, "REJECT_ACCOUNT_PAYMENT"));
    }
}
