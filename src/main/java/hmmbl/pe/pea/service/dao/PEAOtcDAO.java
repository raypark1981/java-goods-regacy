package hmmbl.pe.pea.service.dao;

import hmmbl.pe.pea.vo.PEAOtcCreHisVO;
import org.apache.ibatis.annotations.Mapper;

import java.util.Map;

@Mapper
public interface PEAOtcDAO {

    /** OTC 생성 이력 등록. OTC_CRE_SEQ는 호출 전에 selectMaxOtcCreSeq로 채번해서 넘겨줘야 한다(고객별 +1). */
    void insertOtcCreHis(PEAOtcCreHisVO otcVO);

    /** 고객별 OTC 생성 이력 중 최대 OTC_CRE_SEQ 조회. 등록 이력이 없으면 집계값이 NULL이 되어 MyBatis가 맵 자체를 null로 반환한다. */
    Map<String, Object> selectMaxOtcCreSeq(String mcustNo);

    /** OTC 값(OTC_BCD_CD)으로 최신 발급 이력 조회. 없으면 null. */
    PEAOtcCreHisVO selectOtcCreHisByCode(String otcBcdCd);

    /** OTC 사용(검증 성공) 처리. USE_YN='Y' 등 갱신. 실제 갱신된 row 수를 반환한다. */
    int updateOtcUsed(PEAOtcCreHisVO otcVO);

    /** CU_CUST_INF에 존재하는 고객인지 확인. 존재하면 1, 없으면 null. */
    Integer selectCustExists(String mcustNo);
}
