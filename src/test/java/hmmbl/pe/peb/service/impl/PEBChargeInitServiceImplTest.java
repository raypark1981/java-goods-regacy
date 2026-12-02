package hmmbl.pe.peb.service.impl;

import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.vo.PEAAutoChargeVO;
import hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO;
import hmmbl.pe.peb.vo.PEBChargeInitResVO;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 충전 화면 초기 설정값: 더미 값은 그대로, 연동계좌는 DB(충전계좌 목록)에서 찾아 채우는지 확인한다. */
public class PEBChargeInitServiceImplTest {

    private final List<PEAAutoChargeVO> queriedFilters = new ArrayList<>();

    private PEAAutoChargeVO account(int acntSeq, String bankAcntNm, String acntNo) {
        PEAAutoChargeVO account = new PEAAutoChargeVO();
        account.setMcustNo("TEST0001");
        account.setAcntSeq(acntSeq);
        account.setBankAcntNm(bankAcntNm);
        account.setAcntNo(acntNo);
        return account;
    }

    /** 자동충전 설정 조회 결과. null 이면 설정 이력이 없는 고객. */
    private PEAAutoChrgReqDtlVO autoChrgSetting;

    private PEBChargeInitServiceImpl service(List<PEAAutoChargeVO> accounts) {
        PEAAutoChargeDAO dao = (PEAAutoChargeDAO) Proxy.newProxyInstance(
                PEAAutoChargeDAO.class.getClassLoader(), new Class<?>[]{PEAAutoChargeDAO.class},
                (proxy, method, args) -> {
                    if ("selectChrgAcntList".equals(method.getName())) {
                        queriedFilters.add((PEAAutoChargeVO) args[0]);
                        return accounts;
                    }
                    if ("selectAutoChrgReqDtl".equals(method.getName())) {
                        return autoChrgSetting;
                    }
                    return null;
                });
        return new PEBChargeInitServiceImpl(dao);
    }

    @Test
    public void 화면에_하드코딩돼_있던_값을_그대로_내려준다() {
        PEBChargeInitResVO.Init init = service(Collections.emptyList()).getChargeInit("TEST0001");

        assertEquals(Integer.valueOf(1_998_000), init.getChrgAvalPnt());
        assertEquals(Integer.valueOf(2_000), init.getAvalPnt());
        assertEquals(3, init.getCampaignList().size());
        assertEquals("EN2610010191", init.getCampaignList().get(1).getCampId());
        assertTrue(init.getCampaignList().get(1).getCampCntn().contains("3%"));
        assertEquals("(26년10월30일~11월20일)", init.getCampaignList().get(1).getCampDate());
        assertEquals(3, init.getNoticeList().size());
    }

    @Test
    public void 연동계좌는_충전계좌_목록의_첫번째를_DB에서_찾아_채운다() {
        PEBChargeInitServiceImpl service = service(Arrays.asList(
                account(3, "우리은행", "1002123457392"),
                account(5, "신한은행", "110123458241")));

        PEBChargeInitResVO.LinkedAcnt linkedAcnt = service.getChargeInit("TEST0001").getLinkedAcnt();

        assertNotNull(linkedAcnt);
        assertEquals(Integer.valueOf(3), linkedAcnt.getAcntSeq());
        assertEquals("우리은행", linkedAcnt.getBankName());
        assertEquals("****7392", linkedAcnt.getMaskedAcntNo());
        assertEquals(Integer.valueOf(1), linkedAcnt.getPriority());
        assertEquals("TEST0001", queriedFilters.get(0).getMcustNo());
    }

    @Test
    public void 등록된_계좌가_없으면_연동계좌는_null이다() {
        assertNull(service(Collections.emptyList()).getChargeInit("TEST0001").getLinkedAcnt());
    }

    @Test
    public void 자동충전_설정_여부는_Y로_설정된_경우에만_Y이고_이력이_없거나_해제면_N이다() {
        assertEquals("N", service(Collections.emptyList()).getChargeInit("TEST0001").getAutoChrgYn());

        autoChrgSetting = new PEAAutoChrgReqDtlVO();
        autoChrgSetting.setAutoChrgYn("N");
        assertEquals("N", service(Collections.emptyList()).getChargeInit("TEST0001").getAutoChrgYn());

        autoChrgSetting.setAutoChrgYn("Y");
        assertEquals("Y", service(Collections.emptyList()).getChargeInit("TEST0001").getAutoChrgYn());
    }

    @Test
    public void 충전가능금액은_1000원_단위로_절삭한다() {
        assertEquals(32_000, PEBChargeInitServiceImpl.truncateToChargeUnit(32_100));
        assertEquals(32_000, PEBChargeInitServiceImpl.truncateToChargeUnit(32_999));
        assertEquals(32_000, PEBChargeInitServiceImpl.truncateToChargeUnit(32_000));
        assertEquals(0, PEBChargeInitServiceImpl.truncateToChargeUnit(999));
        assertEquals(0, PEBChargeInitServiceImpl.truncateToChargeUnit(-500));
    }

    @Test
    public void 고객번호가_없으면_예외() {
        assertThrows(IllegalArgumentException.class, () -> service(Collections.emptyList()).getChargeInit(""));
    }
}
