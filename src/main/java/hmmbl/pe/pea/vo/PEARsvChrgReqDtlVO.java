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

    private Integer pty2AcntSeq;       // 2순위계좌순번
    private String pty2BankGbcd;       // 2순위계좌 은행구분코드
    private String pty2BankAcntNm;     // 2순위계좌 은행계좌이름
    private String pty2AcntNo;         // 2순위계좌 계좌번호

    private String rsvChrgMthdGbcd;    // 예약충전방법구분코드 (금액부족/지정일)
    private String rsvChrgPridGbcd;    // 예약충전주기구분코드 (매월/매주)
    private String rsvChrgDluGbcd;     // 예약충전일구분코드 (월~금, 매주 선택 시)
    private String rsvChrgDlu;         // 예약충전일 (1~30, 매월 선택 시)
    private String rsvBsicAmtGbcd;     // 예약기준금액구분코드 (만원~30만원/직접입력)
    private Integer rsvBsicAmt;        // 예약기준금액
    private Integer acntChrgAmt;       // 계좌충전금액

    private String delYn;              // 삭제여부
    private String delDtm;             // 삭제일시

    private String rgstId;             // 등록자ID
    private String rgstIp;             // 등록자IP
    private String regDtm;             // 등록일시
    private String chgpId;             // 변경자ID
    private String chgpIp;             // 변경자IP
    private String chgDtm;             // 변경일시
}
