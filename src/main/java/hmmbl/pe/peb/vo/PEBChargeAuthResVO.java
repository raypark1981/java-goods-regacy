package hmmbl.pe.peb.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * 충전 인증(앱 푸시 / QR) 더미 API 응답 DTO 모음.
 */
public class PEBChargeAuthResVO {

    @Schema(description = "충전 인증 요청(앱 푸시 발송) 결과")
    @Getter
    @Setter
    public static class Push extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "충전 인증 요청번호. 이후 상태 조회에 쓴다", example = "9b2f6a1e-...")
        private String authId;

        @Schema(description = "인증 상태 (PENDING=앱 인증 대기)", example = "PENDING")
        private String status;

        @Schema(description = "인증 남은 시간(초)", example = "180")
        private Integer remainSec;

        @Schema(description = "앱 푸시 발송 여부 (Y=보냄, N=발송 실패. 실패해도 QR로 인증할 수 있어 요청 자체는 성공으로 응답한다)", example = "Y")
        private String pushYn;

        @Schema(description = "앱 푸시 문구", example = "충전을 위한 인증 요청이 도착했어요. ...")
        private String pushMessage;

        @Schema(description = "QR(바코드)로 만들 값. msg=앱에 보여줄 문구(퍼센트 인코딩), vlidEndDtm=인증 만료 시각(yyyyMMddHHmmss)", example = "hpoint://chrgAuthPtnr?msg=2026.11.11%20%EB%93%B1%EB%A1%9D...&vlidEndDtm=20261111100300")
        private String qrValue;
    }

    @Schema(description = "충전 인증 상태")
    @Getter
    @Setter
    public static class Status extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "충전 인증 요청번호", example = "9b2f6a1e-...")
        private String authId;

        @Schema(description = "인증 상태 (PENDING=대기, APPROVED=앱에서 승인됨, EXPIRED=시간 만료)", example = "PENDING")
        private String status;

        @Schema(description = "인증 남은 시간(초). 승인/만료면 0", example = "200")
        private Integer remainSec;

        @Schema(description = "QR(바코드)로 만들 값. 인증 대기(PENDING)일 때만 내려간다. 푸시 응답의 qrValue 와 같은 값", example = "hpoint://chrgAuthPtnr?msg=...&vlidEndDtm=20261111100300")
        private String qrValue;
    }

    @Schema(description = "충전 실행 결과")
    @Getter
    @Setter
    public static class Charge extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "승인원장번호. 충전 완료 화면이 이 값으로 충전 전/후 포인트를 조회한다", example = "202611111746172571")
        private String aprvlLedgNo;
    }

    @Schema(description = "충전 결과(충전 완료 화면용)")
    @Getter
    @Setter
    public static class ChargeResult extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "승인원장번호", example = "202611111746172571")
        private String aprvlLedgNo;

        @Schema(description = "충전된 포인트(OCRN_PNT)", example = "100000")
        private Long chargeAmount;

        @Schema(description = "충전 전 포인트(BEF_RMND_PNT)", example = "2000")
        private Long beforePnt;

        @Schema(description = "충전 후 포인트(충전 전 + 충전된 포인트)", example = "102000")
        private Long afterPnt;
    }
}
