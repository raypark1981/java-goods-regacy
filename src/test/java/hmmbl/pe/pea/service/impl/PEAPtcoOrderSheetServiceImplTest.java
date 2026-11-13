package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.service.dao.PEAOtcDAO;
import hmmbl.pe.pea.vo.CustInfoVO;
import hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO;
import hmmbl.pe.pea.vo.PEAPtcoOrderSheetReq;
import hmmbl.pe.pea.vo.PEAPtcoOrderSheetResVO;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** 주문서 연동정보: 연동계좌 은행명을 은행 코드명(CM_CD_MST.CD_NM)으로 내려주는지 확인한다. */
public class PEAPtcoOrderSheetServiceImplTest {

    private PEAPtcoOrderSheetResVO.Info infoWith(PEAAutoChrgReqDtlVO autoChrgVO) throws Exception {
        PEAOtcDAO otcDao = (PEAOtcDAO) Proxy.newProxyInstance(
                PEAOtcDAO.class.getClassLoader(), new Class<?>[]{PEAOtcDAO.class},
                (proxy, method, args) -> "selectCustInfo".equals(method.getName()) ? new CustInfoVO() : null);
        PEAAutoChargeDAO autoChargeDao = (PEAAutoChargeDAO) Proxy.newProxyInstance(
                PEAAutoChargeDAO.class.getClassLoader(), new Class<?>[]{PEAAutoChargeDAO.class},
                (proxy, method, args) -> {
                    if ("selectAvlbPnt".equals(method.getName())) {
                        return 2000;
                    }
                    return "selectAutoChrgReqDtl".equals(method.getName()) ? autoChrgVO : null;
                });

        PEAPtcoOrderSheetReq.Info reqVO = new PEAPtcoOrderSheetReq.Info();
        reqVO.setMcustNo("TEST0001");
        return new PEAPtcoOrderSheetServiceImpl(otcDao, autoChargeDao).getOrderSheetInfo(reqVO);
    }

    private PEAAutoChrgReqDtlVO autoChrgOn(String bankAcntNm, String bankCdNm) {
        PEAAutoChrgReqDtlVO vo = new PEAAutoChrgReqDtlVO();
        vo.setAutoChrgYn("Y");
        vo.setPty1BankAcntNm(bankAcntNm);
        vo.setPty1BankCdNm(bankCdNm);
        vo.setPty1AcntNo("1002123457392");
        return vo;
    }

    @Test
    public void 연동계좌_은행명은_저장된_이름이_아니라_은행_코드명으로_내려준다() throws Exception {
        PEAPtcoOrderSheetResVO.Info info = infoWith(autoChrgOn("우리", "우리은행"));

        assertNotNull(info.getLinkAcnt());
        assertEquals("우리은행", info.getLinkAcnt().getBankAcntNm());
        assertEquals("7392", info.getLinkAcnt().getAcntNoLast4());
    }

    @Test
    public void 은행_코드명을_못_찾으면_저장된_이름을_쓴다() throws Exception {
        assertEquals("우리", infoWith(autoChrgOn("우리", null)).getLinkAcnt().getBankAcntNm());
        assertEquals("우리", infoWith(autoChrgOn("우리", "  ")).getLinkAcnt().getBankAcntNm());
    }
}
