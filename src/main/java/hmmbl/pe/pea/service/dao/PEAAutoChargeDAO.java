package hmmbl.pe.pea.service.dao;

import hmmbl.pe.pea.vo.PEAAutoChargeReq;
import hmmbl.pe.pea.vo.PEAAutoChargeVO;
import hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO;
import hmmbl.pe.pea.vo.PEAPntAutoChrgHisVO;
import hmmbl.pe.pea.vo.PEAPntInfVO;
import hmmbl.pe.pea.vo.PEAPntPriorityVO;
import hmmbl.pe.pea.vo.PEAPntPrtyChgHisVO;
import hmmbl.pe.pea.vo.PEARsvChrgReqDtlVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface PEAAutoChargeDAO {

    /** 충전 계좌(빌링키) 등록. */
    void insertChrgAcnt(Map<String, Object> acntMap);

    /**
     * 고객별 등록 계좌 목록 조회.
     * 각 계좌마다 자동충전/예약충전 사용여부(autoChrgUseYn / rsvChrgUseYn)와
     * 삭제가능여부(deletableYn)를 계산해서 함께 내려준다.
     */
    List<PEAAutoChargeVO> selectChrgAcntList(PEAAutoChargeVO acntVO);

    /** 충전계좌 삭제 (하드 삭제). 자동/예약충전에 사용 중이면 서비스단에서 막은 뒤 호출한다. 삭제된 row 수 반환. */
    int deleteChrgAcnt(PEAAutoChargeVO acntVO);

    /**
     * 자동충전 등록계좌 빌링키 조회. acntSeq를 주면 그 계좌 1건만, 안 주면(null) 1순위/2순위 전체를
     * 1순위, 2순위 순으로 정렬해서 내려준다.
     */
    List<PEAAutoChargeVO> selectBillingKey(@Param("mcustNo") String mcustNo, @Param("acntSeq") Integer acntSeq);

    /** 고객 자동충전 신청 내역 등록. */
    void insertAutoChrgReqDtl(PEAAutoChrgReqDtlVO reqDtlVO);

    /** 고객 자동충전 신청 내역 조회. 등록 이력이 없으면 null. */
    PEAAutoChrgReqDtlVO selectAutoChrgReqDtl(String mcustNo);

    /** 고객 자동충전 신청 내역 수정 (설정/설정해제 공용). */
    void updateAutoChrgReqDtl(PEAAutoChrgReqDtlVO reqDtlVO);

    /** 고객포인트자동충전이력 등록. */
    void insertPntAutoChrgHis(PEAPntAutoChrgHisVO hisVO);

    /** 고객포인트현황 등록. */
    void insertPntInf(PEAPntInfVO pntInfVO);

    /** 포인트 우선순위 변경 이력 등록. */
    void insertPntPrtyChgHis(PEAPntPrtyChgHisVO prtyChgHisVO);

    /** 고객의 현재 PNT_TYPE_GBCD 조회. AP_CUST_PNT_INF에 고객 행이 없으면 null. */
    String selectCustPntTypeGbcd(String mcustNo);

    /** 고객의 현재 가용포인트(AVLB_PNT, 잔액) 조회. AP_CUST_PNT_INF에 고객 행이 없으면 null. */
    Integer selectAvlbPnt(String mcustNo);

    /** 포인트유형(우선순위) 선택지 목록 + 고객의 현재 선택 여부 조회. */
    List<PEAPntPriorityVO> selectPntPriorityList(String mcustNo);

    /** 고객포인트현황의 PNT_TYPE_GBCD만 수정. AP_CUST_PNT_INF에 고객 행이 없으면 0건. */
    int updatePntInfPntType(PEAPntInfVO pntInfVO);

    /**
     * 동일 스케줄(충전방법+주기+일구분+충전일) 중복 등록 건수 조회 (삭제된 건 제외).
     * rsvChrgReqDtlVO.reqSeq가 있으면(수정 모드) 그 건 자신은 제외하고 카운트한다.
     */
    int selectRsvChrgDupCnt(PEARsvChrgReqDtlVO rsvChrgReqDtlVO);

    /** 고객 예약 충전 신청 내역 등록. */
    void insertRsvChrgReqDtl(PEARsvChrgReqDtlVO rsvChrgReqDtlVO);

    /** 고객별 예약충전 신청 내역 중 최대 REQ_SEQ 조회. 등록 이력이 없으면 집계값이 NULL이 되어 MyBatis가 맵 자체를 null로 반환한다. */
    Map<String, Object> selectMaxRsvChrgReqSeq(String mcustNo);

    /** 고객 예약충전 신청 내역 목록 조회 (삭제되지 않은 건만, REQ_SEQ 오름차순). */
    List<PEARsvChrgReqDtlVO> selectRsvChrgReqDtlList(String mcustNo);

    /** 고객 예약충전 신청 내역 수정 (편집/해제 공용). 계좌/충전조건/DEL_YN을 포함해 전체 필드를 갱신한다. 실제 갱신된 row 수를 반환한다. */
    int updateRsvChrgReqDtl(PEARsvChrgReqDtlVO rsvChrgReqDtlVO);

    /** mcustNo + paymentKey로 원본 충전 이력 조회. 취소 요청 시 소유권 확인 및 원본 정보(orderId, 충전금액) 재사용에 사용. */
    PEAPntAutoChrgHisVO selectPntAutoChrgHisByPaymentKey(@Param("mcustNo") String mcustNo, @Param("paymentKey") String paymentKey);

    /**
     * 자동충전 요청(결제KEY) 정보로 requestAutoCharge 요청 VO를 채워 조회. 없으면 null.
     * C 승인 서버가 AP_AUTO_CHRG_REQN_HIS 에 저장해 둔 고객번호(결제KEY 로 조회)와 충전금액. 계좌는 비워 두며 requestAutoCharge 가 고객의 자동충전 1순위 계좌를 쓴다.
     */
    PEAAutoChargeReq.Charge selectAutoChrgTargetInfo(PEAAutoChargeReq.ChargeRanNum reqVO);

    /** 고객별 등록된 충전계좌 중 최대 ACNT_SEQ 조회. 등록된 계좌가 없으면 집계값이 NULL이 되어 MyBatis가 맵 자체를 null로 반환한다. */
    Map<String, Object> selectMaxAcntSeq(String mcustNo);
}