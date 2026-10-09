package hmmbl.pe.pea.vo;

import hmfrnt.web.BaseVo;
import lombok.Getter;
import lombok.Setter;

/**
 * AP_CUST_RSV_CHRG_REQ_DTL (고객 예약 충전 신청 내역) VO.
 * PK: MCUST_NO + REQ_SEQ
 */
@Getter
@Setter
public class PEARsvChrgReqDtlVO extends BaseVo {

    private static final long serialVersionUID = 1L;

    private String mcustNo;            // 고객번호
    private Integer reqSeq;            // 신청순번

    private Integer pty1AcntSeq;       // 1순위계좌순번
    private String pty1BankGbcd;       // 1순위계좌 은행구분코드
    private String pty1BankAcntNm;     // 1순위계좌 은행계좌이름
    private String pty1AcntNo;         // 1순위계좌 계좌번호
    private String pty1AcntNoLast4;    // 1순위계좌 계좌번호 뒷 4자리 (화면표시용: "국민은행(0390)" 형태 - SQL SUBSTR로 계산)

    private Integer pty2AcntSeq;       // 2순위계좌순번
    private String pty2BankGbcd;       // 2순위계좌 은행구분코드
    private String pty2BankAcntNm;     // 2순위계좌 은행계좌이름
    private String pty2AcntNo;         // 2순위계좌 계좌번호
    private String pty2AcntNoLast4;    // 2순위계좌 계좌번호 뒷 4자리

    private String rsvChrgMthdGbcd;    // 예약충전방법구분코드 (금액부족/지정일)
    private String rsvChrgPridGbcd;    // 예약충전주기구분코드 (매월/매주)
    private String rsvChrgPridNm;      // 예약충전주기명 (CM_CD_MST 조인, 예: 매월/매주)
    // 예약충전일구분코드 (CM_CD_MST, CSF_CD='RSV_CHRG_DLU_GBCD'): 01=일~07=토(요일, 일요일부터 시작) - 매주(01) 전용.
    // 08=말일/09=직접입력은 폐지(2026-10-07). 매월(02)은 이 값을 비우고 rsvChrgDlu(1~31)만 쓴다.
    // 주의: ISO DayOfWeek(1=월~7=일)와 시작 요일이 달라서 그대로 변환하면 안 됨 - PEAAutoChargeServiceImpl.parseWeekdayGbcd() 참조.
    private String rsvChrgDluGbcd;
    private String rsvChrgDluGbcdNm;   // 예약충전일구분명 (CM_CD_MST 조인 - 예: 월/말일/직접입력)
    private String rsvChrgDlu;         // 예약충전일 (1~31) - 매월(02) 전용. 그 달에 없는 날은 말일에 실행. 매주는 비워야 함
    private String rsvBsicAmtGbcd;     // 예약기준금액구분코드 (만원~30만원/직접입력)
    private Integer rsvBsicAmt;        // 예약기준금액
    private Integer rsvChrgAmt;        // 예약충전금액 (배치가 결제할 고정 금액)

    // 아래 둘은 DB 컬럼이 아니라 조회 시 서비스단에서 계산해서 채워주는 화면 표시용 값.
    private String rsvChrgScheduleNm;  // 충전 일정 표시문구 (예: "매월 말일 오전 00시", "매주 월요일 오전 00시")
    private String nextChrgDtm;        // 다음 충전 일정 (yyyyMMdd) - 현재 시각 기준으로 계산한 다음 실행일

    private String delYn;              // 삭제여부
    private String delDtm;             // 삭제일시

    private String rgstId;             // 등록자ID
    private String rgstIp;             // 등록자IP
    private String regDtm;             // 등록일시
    private String chgpId;             // 변경자ID
    private String chgpIp;             // 변경자IP
    private String chgDtm;             // 변경일시
}
