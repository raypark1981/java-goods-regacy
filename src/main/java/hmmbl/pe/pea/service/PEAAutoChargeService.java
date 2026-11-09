package hmmbl.pe.pea.service;

import hmmbl.pe.pea.vo.PEAAutoChargeReq;
import hmmbl.pe.pea.vo.PEAAutoChargeResVO;
import hmmbl.pe.pea.vo.PEAAutoChargeVO;
import hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO;
import hmmbl.pe.pea.vo.PEAPntPriorityVO;
import hmmbl.pe.pea.vo.PEARsvChrgReqDtlVO;

import javax.servlet.http.HttpServletRequest;
import java.util.List;

public interface PEAAutoChargeService {

    /** 빌링키 발급 및 저장. 토스 인증 완료 후 authKey + customerKey로 billingKey를 발급받아 DB에 저장한다. */
    PEAAutoChargeResVO issueBillingKey(PEAAutoChargeReq.BillingAuthIssue reqVO, HttpServletRequest request) throws Exception;

    /** 자동충전 결제 요청. 빌링키 조회 → 금액 산정 → 토스 결제 → NICE 포인트 충전 순으로 처리한다. */
    PEAAutoChargeResVO requestAutoCharge(PEAAutoChargeReq.Charge reqVO) throws Exception;

    /**
     * POS 승인 서버(C)용 충전 대상 조회. C 가 DB(AP_AUTO_CHRG_REQN_HIS)에 저장한 난수 결제KEY로
     * 충전금액/1순위 계좌를 조회해 requestAutoCharge 요청 VO(Charge)를 채워 돌려준다.
     * 컨트롤러가 이 결과를 그대로 requestAutoCharge 에 넘긴다.
     */
    PEAAutoChargeReq.Charge selectAutoChrgTargetInfo(PEAAutoChargeReq.ChargeRanNum reqVO) throws Exception;

    /**
     * POS 승인 서버(C)용 자동충전 결제 (서비스 일원화 버전). 난수 결제KEY 로 충전 대상을 조회(selectAutoChrgTargetInfo)해
     * Charge 를 채운 뒤 requestAutoCharge 까지 서비스 안에서 이어서 처리한다. 컨트롤러는 이 메서드 한 번만 호출하면 된다.
     */
    PEAAutoChargeResVO requestAutoChargeWithRandomNum(PEAAutoChargeReq.ChargeRanNum reqVO) throws Exception;

    /**
     * POS 승인 서버(C)용 자동충전 사용취소. 난수 결제KEY 로 원 충전의 paymentKey/나이스 승인번호를 조회해 취소(토스 → 나이스)하고,
     * 결과(RESP_CD/RESP_MSG 등)를 난수 테이블의 사용취소(40) 행에 갱신한다. 컨트롤러는 이 메서드 한 번만 호출한다.
     */
    PEAAutoChargeResVO cancelAutoChargeWithRandomNum(PEAAutoChargeReq.CancelRanNum reqVO) throws Exception;

    /** 자동충전 결제 취소 요청. NICE 포인트 충전 실패 시 토스 결제를 취소한다. */
    PEAAutoChargeResVO cancelAutoCharge(PEAAutoChargeReq.Cancel reqVO) throws Exception;

    /** 자동충전 설정 조회. 등록 이력이 없으면 null. */
    PEAAutoChrgReqDtlVO getAutoChrgSetting(PEAAutoChargeReq.AutoChrgInquiry reqVO) throws Exception;

    /** 자동충전 설정. 등록 이력이 없으면 신규 등록, 있으면 AUTO_CHRG_YN=Y로 갱신. */
    PEAAutoChrgReqDtlVO setAutoCharge(PEAAutoChargeReq.AutoChrgSet reqVO, HttpServletRequest request) throws Exception;

    /** 자동충전 설정 해제. AUTO_CHRG_YN=N으로 갱신 (1/2순위 계좌는 유지). */
    PEAAutoChrgReqDtlVO unsetAutoCharge(PEAAutoChargeReq.AutoChrgUnset reqVO, HttpServletRequest request) throws Exception;

    /** 예약충전 목록 조회. */
    List<PEARsvChrgReqDtlVO> getRsvChrgList(PEAAutoChargeReq.RsvChrgInquiry reqVO) throws Exception;

    /** 예약충전 설정(신규 등록). 등록 후 갱신된 목록을 반환한다. */
    List<PEARsvChrgReqDtlVO> setRsvCharge(PEAAutoChargeReq.RsvChrgSet reqVO, HttpServletRequest request) throws Exception;

    /** 예약충전 설정 해제. reqSeq 건을 소프트 삭제하고 갱신된 목록을 반환한다. */
    List<PEARsvChrgReqDtlVO> unsetRsvCharge(PEAAutoChargeReq.RsvChrgUnset reqVO, HttpServletRequest request) throws Exception;

    /** 포인트 사용 우선순위 선택지 + 고객의 현재 선택 여부 조회. */
    List<PEAPntPriorityVO> getPntPriorityList(PEAAutoChargeReq.PntPriorityInquiry reqVO) throws Exception;

    /** 포인트 사용 우선순위 설정. 값이 실제로 바뀐 경우에만 갱신 + 변경이력을 남긴다. */
    List<PEAPntPriorityVO> setPntPriority(PEAAutoChargeReq.PntPrioritySet reqVO, HttpServletRequest request) throws Exception;

    /** 고객별 등록계좌 목록 조회. 계좌별 자동/예약충전 사용여부·삭제가능여부 포함. */
    List<PEAAutoChargeVO> getChrgAcntList(PEAAutoChargeReq.ChrgAcntInquiry reqVO) throws Exception;

    /**
     * 충전계좌 삭제. 자동충전/예약충전에 사용 중인 계좌는 삭제할 수 없다(예외).
     * 삭제 후 갱신된 계좌 목록을 반환한다.
     */
    List<PEAAutoChargeVO> deleteChrgAcnt(PEAAutoChargeReq.ChrgAcntDelete reqVO) throws Exception;
}
