package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.service.dao.PEAPrepPointDAO;
import hmmbl.pe.pea.vo.PEAPrepPointReq;
import hmmbl.pe.pea.vo.PEAPrepPointResVO;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class PEAPrepPointServiceImplTest {

    private static PEAPrepPointServiceImpl serviceReturning(String cnclYn) {
        return new PEAPrepPointServiceImpl((mcustNo, alcoChrgAprvlNo) -> cnclYn);
    }

    private static PEAPrepPointReq.CnclInquiry req(String mcustNo, String aprvlNo) {
        PEAPrepPointReq.CnclInquiry r = new PEAPrepPointReq.CnclInquiry();
        r.setMcustNo(mcustNo);
        r.setAlcoChrgAprvlNo(aprvlNo);
        return r;
    }

    @Test
    void 적립취소_행이_있으면_Y() throws Exception {
        PEAPrepPointResVO.CnclInquiry res = serviceReturning("Y").selectChrgCnclYn(req("TEST0001", " 30001234 "));

        assertEquals("Y", res.getCnclYn());
        assertEquals("30001234", res.getAlcoChrgAprvlNo());   // 앞뒤 공백은 제거
    }

    @Test
    void 적립취소_행이_없으면_N() throws Exception {
        assertEquals("N", serviceReturning("N").selectChrgCnclYn(req("TEST0001", "30001234")).getCnclYn());
    }

    @Test
    void 충전_행이_없으면_예외() {
        assertThrows(IllegalStateException.class, () -> serviceReturning(null).selectChrgCnclYn(req("TEST0001", "30001234")));
    }

    @Test
    void 필수값이_없으면_예외() {
        PEAPrepPointServiceImpl service = serviceReturning("N");
        assertThrows(IllegalArgumentException.class, () -> service.selectChrgCnclYn(req(null, "30001234")));
        assertThrows(IllegalArgumentException.class, () -> service.selectChrgCnclYn(req("TEST0001", "  ")));
        assertThrows(IllegalArgumentException.class, () -> service.selectChrgCnclYn(null));
    }
}
