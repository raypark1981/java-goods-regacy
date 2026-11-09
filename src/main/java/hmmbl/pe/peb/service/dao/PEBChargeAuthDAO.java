package hmmbl.pe.peb.service.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface PEBChargeAuthDAO {

    /** DB 서버의 현재 시각(yyyyMMddHHmmss). 인증 시작 기준 시각으로 쓴다 (WAS와 DB의 시계가 다를 수 있어서). */
    String selectDbNow();

    /**
     * 인증 시작 시각(startDtm)부터 validSㅔㅁec초 이내에 쌓인 간편인증 이력을 오래된 순으로 조회한다.
     * 한 건이라도 있으면 그 고객이 앱에서 인증을 마친 것으로 본다. (성공 여부 컬럼은 따로 보지 않는다)
     * 각 row 의 키는 컬럼명 그대로(대문자): SIMP_CERT_REQN_SEQ, MCUST_NO, REG_DTM.
     */
    List<Map<String, Object>> selectSimpCertList(@Param("mcustNo") String mcustNo,
                                           @Param("startDtm") String startDtm,
                                           @Param("validSec") int validSec,
                                           @Param("certPurpseGbcd") String certPurpseGbcd,
                                           @Param("certTypeGbcd") String certTypeGbcd);
}
