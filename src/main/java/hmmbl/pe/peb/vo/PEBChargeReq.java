package hmmbl.pe.peb.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * 포인트충전 홈페이지 화면(충전방법) API 요청 DTO 모음.
 */
public class PEBChargeReq {

    @Getter
    @Setter
    public static class ChargeWebInfo extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "접속 디바이스 구분 (pc/mobile). 미입력 시 pc로 처리", example = "pc")
        private String deviceType;
    }
}
