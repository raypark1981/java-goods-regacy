package hmmbl.pe.peb.service.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Map;

/**
 * 충전 원장(AP_TRAN_LEDG_DTL / AP_TRAN_LEDG_PTC_DTL) DAO. 충전 완료 화면의 "충전 전/후 포인트"를 읽는다.
 * 결과 Map 의 키는 컬럼명 그대로(대문자)다. Oracle NUMBER 는 BigDecimal 등으로 오므로 Number 로 받아 쓴다.
 */
@Mapper
public interface PEBChargeLedgerDAO {

    /** 충전 직전 잔액 조회. 이 고객의 해당 승인원장번호 충전(TRAN_TYPE_GBCD = '10') 건이 없으면 null. 키: APRVL_LEDG_NO, BEF_RMND_PNT */
    Map<String, Object> selectChargeLedger(@Param("mcustNo") String mcustNo,
                                           @Param("aprvlLedgNo") String aprvlLedgNo);

    /** 그 거래로 발생한 포인트 조회. 여러 건이면 가장 최근 1건. 없으면 null. 키: OCRN_PNT */
    Map<String, Object> selectLatestLedgerPtc(@Param("aprvlLedgNo") String aprvlLedgNo);

    /** [로컬 더미 충전용] 거래원장 1건 저장. 회사에서는 실제 충전 처리가 원장을 쌓으니 쓰지 않는다. */
    int insertDummyLedger(@Param("aprvlLedgNo") String aprvlLedgNo,
                          @Param("mcustNo") String mcustNo,
                          @Param("befRmndPnt") long befRmndPnt,
                          @Param("regDtm") String regDtm);

    /** [로컬 더미 충전용] 거래원장참여사상세 1건 저장. */
    int insertDummyLedgerPtc(@Param("apledgPtcno") String apledgPtcno,
                             @Param("aprvlLedgNo") String aprvlLedgNo,
                             @Param("ocrnPnt") long ocrnPnt,
                             @Param("regDtm") String regDtm);
}
