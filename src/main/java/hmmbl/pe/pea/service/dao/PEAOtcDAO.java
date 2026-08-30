package hmmbl.pe.pea.service.dao;

import hmmbl.pe.pea.vo.PEAOtcCreHisVO;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PEAOtcDAO {

    /** OTC 생성 이력 등록. OTC_CRE_SEQ는 시퀀스(AP_CUST_OTC_CRE_HIS_SEQ)로 채번한다. */
    void insertOtcCreHis(PEAOtcCreHisVO otcVO);

    /** OTC 값(OTC_BCD_CD)으로 최신 발급 이력 조회. 없으면 null. */
    PEAOtcCreHisVO selectOtcCreHisByCode(String otcBcdCd);

    /** OTC 사용(검증 성공) 처리. USE_YN='Y' 등 갱신. 실제 갱신된 row 수를 반환한다. */
    int updateOtcUsed(PEAOtcCreHisVO otcVO);
}
