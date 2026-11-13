package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.service.PEAPtcoOrderSheetService;
import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.service.dao.PEAOtcDAO;
import hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO;
import hmmbl.pe.pea.vo.PEAPtcoOrderSheetReq;
import hmmbl.pe.pea.vo.PEAPtcoOrderSheetResVO;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PEAPtcoOrderSheetServiceImpl implements PEAPtcoOrderSheetService {

    private static final Logger logger = LoggerFactory.getLogger(PEAPtcoOrderSheetServiceImpl.class);

    // 임시 확인 TODO 캠페인(추가적립 배너)이 어디서 내려오는 값인지 아직 몰라서 하드코딩.
    // 실제로는 캠페인 조회 쿼리/CMS로 대체되고, 진행 중인 캠페인이 없으면 campYn='N' + 빈 목록이 된다.
    private static final String DUMMY_CAMP_MSG = "h.point 5만원 이상 충전 시 5% 추가적립";
    private static final String DUMMY_CAMP_PERIOD = "6/14~6/20";

    private final PEAOtcDAO peaOtcDAO;
    private final PEAAutoChargeDAO peaAutoChargeDAO;

    @Override
    public PEAPtcoOrderSheetResVO.Info getOrderSheetInfo(PEAPtcoOrderSheetReq.Info reqVO) throws Exception {
        logger.debug("getOrderSheetInfo start - mcustNo: {}, ptcoId: {}, ptcoChId: {}",
                reqVO.getMcustNo(), reqVO.getPtcoId(), reqVO.getPtcoChId());

        validateCustExists(reqVO.getMcustNo());

        // 가용포인트: AP_CUST_PNT_INF에 고객 행이 없으면(포인트 이력 없음) 0으로 내려준다.
        Integer avlbPnt = peaAutoChargeDAO.selectAvlbPnt(reqVO.getMcustNo());

        // 자동충전: 설정 이력이 없거나 AUTO_CHRG_YN이 'Y'가 아니면 OFF.
        PEAAutoChrgReqDtlVO autoChrgVO = peaAutoChargeDAO.selectAutoChrgReqDtl(reqVO.getMcustNo());
        boolean isAutoChrgOn = autoChrgVO != null && "Y".equals(autoChrgVO.getAutoChrgYn());

        PEAPtcoOrderSheetResVO.Info resVO = new PEAPtcoOrderSheetResVO.Info();
        resVO.setMcustNo(reqVO.getMcustNo());
        resVO.setAvlbPnt(avlbPnt == null ? 0 : avlbPnt);
        resVO.setAutoChrgYn(isAutoChrgOn ? "Y" : "N");
        if (isAutoChrgOn) {
            resVO.setLinkAcnt(buildLinkAcnt(autoChrgVO));
        }
        resVO.setCampYn("Y");
        resVO.setCampList(buildDummyCampList());

        logger.info("참여사 주문서 연동정보 조회 완료 - mcustNo: {}, ptcoId: {}, autoChrgYn: {}",
                reqVO.getMcustNo(), reqVO.getPtcoId(), resVO.getAutoChrgYn());
        return resVO;
    }

    /** CU_CUST_INF에 존재하는 고객인지 확인한다. 없으면 예외를 던진다. */
    private void validateCustExists(String mcustNo) {
        if (mcustNo == null || mcustNo.isEmpty()) {
            throw new IllegalArgumentException("통합회원번호는 필수입니다.");
        }
        if (peaOtcDAO.selectCustInfo(mcustNo) == null) {
            logger.warn("존재하지 않는 고객 - mcustNo: {}", mcustNo);
            throw new IllegalStateException("존재하지 않는 고객입니다.");
        }
    }

    /**
     * 연동계좌 = 자동충전 1순위 계좌. 외부(제휴사)로 나가는 값이라 계좌번호 전체는 내려주지 않고 끝 4자리만 내려준다.
     * 1순위 계좌 정보가 없으면 null (응답에서 linkAcnt가 빠진다).
     */
    private PEAPtcoOrderSheetResVO.LinkAcnt buildLinkAcnt(PEAAutoChrgReqDtlVO autoChrgVO) {
        // 은행명은 계좌에 저장된 이름("우리")이 아니라 은행 코드명(BANK_GBCD → "우리은행")으로 내려준다. 코드명을 못 찾으면 저장된 이름을 쓴다.
        String bankName = isBlank(autoChrgVO.getPty1BankCdNm()) ? autoChrgVO.getPty1BankAcntNm() : autoChrgVO.getPty1BankCdNm();
        if (bankName == null) {
            return null;
        }

        PEAPtcoOrderSheetResVO.LinkAcnt linkAcnt = new PEAPtcoOrderSheetResVO.LinkAcnt();
        linkAcnt.setBankAcntNm(bankName);
        linkAcnt.setAcntNoLast4(extractLast4(autoChrgVO.getPty1AcntNo()));
        return linkAcnt;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String extractLast4(String acntNo) {
        if (acntNo == null || acntNo.isEmpty()) {
            return null;
        }
        return acntNo.length() <= 4 ? acntNo : acntNo.substring(acntNo.length() - 4);
    }

    private List<PEAPtcoOrderSheetResVO.Camp> buildDummyCampList() {
        PEAPtcoOrderSheetResVO.Camp camp = new PEAPtcoOrderSheetResVO.Camp();
        camp.setCampMsg(DUMMY_CAMP_MSG);
        camp.setCampPeriod(DUMMY_CAMP_PERIOD);
        return Collections.singletonList(camp);
    }
}
