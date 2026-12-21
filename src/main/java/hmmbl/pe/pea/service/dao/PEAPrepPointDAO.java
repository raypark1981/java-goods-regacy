package hmmbl.pe.pea.service.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PEAPrepPointDAO {

    /**
     * 충전 취소 완료 여부 조회. 적립(10) 행의 ALCO_CHRG_APRVL_NO 를 원승인번호(ALCO_CHRG_ORAPNO)로 가리키는 적립취소(20) 행이 있으면 'Y', 없으면 'N'.
     * 해당 충전(적립) 행이 없으면 null(승인번호가 틀렸거나 다른 회원의 건).
     */
    String selectChrgCnclYn(@Param("mcustNo") String mcustNo, @Param("alcoChrgAprvlNo") String alcoChrgAprvlNo);
}
