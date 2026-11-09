package hmmbl.pe.peb.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * 충전 인증(앱 푸시 / QR) 더미 API 요청 DTO 모음.
 */
public class PEBChargeAuthReq {

    @Schema(description = "충전 인증 요청(앱 푸시 발송) 요청")
    @Getter
    @Setter
        public static class AuthPush extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "통합회원번호", example = "TEST0001")
        private String mcustNo;

        @Schema(description = "충전 금액(원)", example = "100000")
        private Integer chrgAmt;

        @Schema(description = "연동계좌 순번(AP_CUST_CHRG_ACNT_MNG.ACNT_SEQ). 서버가 이 계좌의 은행명/끝 4자리를 조회해 푸시 문구에 쓴다", example = "1")
        private Integer acntSeq;
    
    }

    @Schema(description = "충전 인증 상태 조회 / 승인(테스트) 요청")
    @Getter
    @Setter
    public static class AuthId extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "충전 인증 요청번호 (푸시 발송 응답으로 받은 값)", example = "9b2f6a1e-...")
        private String authId;
    }
}
