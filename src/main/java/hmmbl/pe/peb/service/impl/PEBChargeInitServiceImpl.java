package hmmbl.pe.peb.service.impl;

import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.vo.PEAAutoChargeVO;
import hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO;
import hmmbl.pe.peb.service.PEBChargeInitService;
import hmmbl.pe.peb.vo.PEBChargeInitResVO;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;

/**
 * 충전 화면 초기 설정값 더미 구현. DB 연동 없이 고정값을 내려준다.
 *
 * <p>실제 구현으로 바꿀 때 값별로 이런 곳에서 가져오면 된다 (회사에서 로직 구성 예정).
 * <ul>
 *   <li>chrgAvalPnt / avalPnt : 회원 보유포인트·충전가능포인트 조회 (chargeWebInfo 의 hdgm.chrgAvalPnt / avalPnt 와 같은 출처)</li>
 *   <li>campaignList : 진행 중인 충전 캠페인 조회 (CP_CAMP_MST + CP_OFR_MST). 없으면 빈 목록, 여러 건이면 건수만큼 내려준다</li>
 *   <li>linkedAcnt : <b>실제 DB 조회</b>. 이 고객의 충전계좌 목록(selectChrgAcntList, 삭제 제외)의 첫 번째 계좌. 계좌가 없으면 null</li>
 *   <li>autoChrgYn : <b>실제 DB 조회</b>. 자동충전 설정(selectAutoChrgReqDtl)의 AUTO_CHRG_YN. 설정 이력이 없으면 N</li>
 *   <li>noticeList : 공통코드 또는 CMS</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class PEBChargeInitServiceImpl implements PEBChargeInitService {

    private static final Logger logger = LoggerFactory.getLogger(PEBChargeInitServiceImpl.class);

    private final PEAAutoChargeDAO peaAutoChargeDAO;

    // 가이드 화면 설계의 예시 값
    private static final int DUMMY_CHRG_AVAL_PNT = 1_998_000;
    private static final int DUMMY_AVAL_PNT = 2_000;

    // 충전은 1,000원 단위로만 가능 → 충전가능금액도 이 단위로 절삭
    private static final int CHARGE_UNIT = 1_000;

    @Override
    public PEBChargeInitResVO.Init getChargeInit(String mcustNo) {
        logger.debug("getChargeInit start - mcustNo: {}", mcustNo);

        if (mcustNo == null || mcustNo.isEmpty()) {
            throw new IllegalArgumentException("고객번호는 필수입니다.");
        }

        PEBChargeInitResVO.Init init = new PEBChargeInitResVO.Init();
        init.setChrgAvalPnt(truncateToChargeUnit(DUMMY_CHRG_AVAL_PNT));
        init.setAvalPnt(DUMMY_AVAL_PNT);
        init.setCampaignList(buildDummyCampaignList());
        init.setLinkedAcnt(findLinkedAcnt(mcustNo));
        init.setAutoChrgYn(findAutoChrgYn(mcustNo));
        init.setNoticeList(buildDummyNoticeList());

        logger.debug("getChargeInit end");
        return init;
    }

    // 충전가능금액은 충전 단위(1,000원)로 절삭해서 내려준다. 예) 32,100 → 32,000. 음수는 0.
    static int truncateToChargeUnit(int amount) {
        if (amount <= 0) {
            return 0;
        }
        return amount / CHARGE_UNIT * CHARGE_UNIT;
    }

    // 자동충전 설정 여부. 설정 이력이 없거나 AUTO_CHRG_YN 이 'Y' 가 아니면 'N'. (주문서 연동정보 조회와 같은 기준)
    private String findAutoChrgYn(String mcustNo) {
        PEAAutoChrgReqDtlVO autoChrg = peaAutoChargeDAO.selectAutoChrgReqDtl(mcustNo);
        if (autoChrg != null && "Y".equals(autoChrg.getAutoChrgYn())) {
            return "Y";
        }
        return "N";
    }

    // 이 고객의 연동계좌(충전에 쓸 1순위 계좌)를 DB 에서 찾는다. 등록된 계좌가 없으면 null.
    // selectChrgAcntList 는 삭제된 계좌(DEL_YN='Y')를 빼고, 자동충전 1/2순위 → 계좌순번 순으로 정렬해 내려준다. 그 첫 번째를 쓴다.
    // 임시 확인 TODO 충전 화면의 "1순위 계좌"를 고르는 기준이 이것과 다르면(예: 별도의 충전 우선순위 컬럼) 여기만 바꾼다.
    private PEBChargeInitResVO.LinkedAcnt findLinkedAcnt(String mcustNo) {
        PEAAutoChargeVO filter = new PEAAutoChargeVO();
        filter.setMcustNo(mcustNo);

        List<PEAAutoChargeVO> accounts = peaAutoChargeDAO.selectChrgAcntList(filter);
        if (accounts == null || accounts.isEmpty()) {
            return null;
        }

        PEAAutoChargeVO account = accounts.get(0);
        PEBChargeInitResVO.LinkedAcnt linkedAcnt = new PEBChargeInitResVO.LinkedAcnt();
        linkedAcnt.setAcntSeq(account.getAcntSeq());
        linkedAcnt.setBankName(account.getBankAcntNm());
        linkedAcnt.setMaskedAcntNo(maskAccountNumber(account.getAcntNo()));
        linkedAcnt.setPriority(1);
        return linkedAcnt;
    }

    // 계좌번호는 끝 4자리만 보여준다. (4자리보다 짧으면 숨길 수 있는 만큼만 전부 가린다)
    private String maskAccountNumber(String acntNo) {
        if (acntNo == null || acntNo.isEmpty()) {
            return "";
        }
        String last4 = acntNo.length() < 4 ? acntNo : acntNo.substring(acntNo.length() - 4);
        return "****" + last4;
    }

    // 더미 캠페인 3건. 회사 DB 의 캠페인 조회 결과(CAMP_ID, CAMP_CNTN, CAMP_DATE, OFR_TYPE_GBCD)와 같은 모양이다.
    // TODO 실제로는 CP_CAMP_MST / CP_OFR_MST 조회 결과로 교체한다.
    private List<PEBChargeInitResVO.Campaign> buildDummyCampaignList() {
        return Arrays.asList(
                buildCampaign("EN2610010189", "h.point 충전 시 100포인트 추가 적립", "(26년10월29일~11월11일)", "02"),
                buildCampaign("EN2610010191", "h.point 5만원 이상 충전 시 3% 추가 적립", "(26년10월30일~11월20일)", "01"),
                buildCampaign("EN2611010028", "h.point 5만원 이상 충전 시 100포인트 추가 적립", "(26년11월01일~27년12월31일)", "02")
        );
    }

    private PEBChargeInitResVO.Campaign buildCampaign(String campId, String campCntn, String campDate, String ofrTypeGbcd) {
        PEBChargeInitResVO.Campaign campaign = new PEBChargeInitResVO.Campaign();
        campaign.setCampId(campId);
        campaign.setCampCntn(campCntn);
        campaign.setCampDate(campDate);
        campaign.setOfrTypeGbcd(ofrTypeGbcd);
        return campaign;
    }

    private List<PEBChargeInitResVO.Notice> buildDummyNoticeList() {
        return Arrays.asList(
                buildNotice("안내 항목 1", "실제 안내 문구로 교체해 주세요."),
                buildNotice("안내 항목 2", "실제 안내 문구로 교체해 주세요."),
                buildNotice("안내 항목 3", "실제 안내 문구로 교체해 주세요.")
        );
    }

    private PEBChargeInitResVO.Notice buildNotice(String title, String content) {
        PEBChargeInitResVO.Notice notice = new PEBChargeInitResVO.Notice();
        notice.setTitle(title);
        notice.setContent(content);
        return notice;
    }
}
