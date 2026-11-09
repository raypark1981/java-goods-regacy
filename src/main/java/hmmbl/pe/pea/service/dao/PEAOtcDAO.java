package hmmbl.pe.pea.service.dao;

import hmmbl.pe.pea.vo.CustInfoVO;
import hmmbl.pe.pea.vo.PEAOtcCreHisVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Map;

@Mapper
public interface PEAOtcDAO {

    /** OTC 생성 이력 등록. OTC_CRE_SEQ는 호출 전에 selectMaxOtcCreSeq로 채번해서 넘겨줘야 한다(고객별 +1). */
    void insertOtcCreHis(PEAOtcCreHisVO otcVO);

    /** 고객별 OTC 생성 이력 중 최대 OTC_CRE_SEQ 조회. 등록 이력이 없으면 집계값이 NULL이 되어 MyBatis가 맵 자체를 null로 반환한다. */
    Map<String, Object> selectMaxOtcCreSeq(String mcustNo);

    /**
     * 활성 OTC 중 같은 값(OTC_BCD_CD)이 이미 있는지 건수 조회. 활성 = 미사용(USE_YN='N') + 유효종료일시 미경과.
     * 발급(insertOtcCreHis) 전에 호출해서 활성 코드 중복을 막는다 (verifyOtc 는 OTC 값만으로 건을 찾기 때문).
     */
    int selectActiveOtcCnt(@Param("otcBcdCd") String otcBcdCd, @Param("nowDtm") String nowDtm);

    /** OTC 값(OTC_BCD_CD)으로 최신 발급 이력 조회. 없으면 null. */
    PEAOtcCreHisVO selectOtcCreHisByCode(String otcBcdCd);

    /** OTC 사용(검증 성공) 처리. USE_YN='Y' 등 갱신. 실제 갱신된 row 수를 반환한다. */
    int updateOtcUsed(PEAOtcCreHisVO otcVO);

    /** 고객의 카드번호(PE_CRD_MST.PREP_CRD_NO) 조회. 카드 정보가 없으면 null. OTC 발급 시 CRD_NO 에 채운다. */
    String selectCustCrdNo(String mcustNo);

    /**
     * CU_CUST_INF 고객 표시정보(이름/이메일) 조회. 존재하지 않으면 null.
     * 존재여부 확인(validateCustExists)과 자동충전 토스 결제요청용 고객명/이메일 조회에 공용으로 쓴다.
     */
    CustInfoVO selectCustInfo(String mcustNo);
}
