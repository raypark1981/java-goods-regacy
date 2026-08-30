package hmmbl.openapi.otc.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * OTC Open API 응답 DTO 모음.
 */
public class OtcOpenApiResVO {

    @Getter
    @Setter
    public static class Issue extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "통합회원번호")
        private String mcustNo;

        @Schema(description = "OTC 값 (바코드에 그대로 인코딩)")
        private String otcBcdCd;

        @Schema(description = "유효종료일시 (yyyyMMddHHmmss)")
        private String vlidEndDtm;
    }

    @Getter
    @Setter
    public static class Verify extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "통합회원번호")
        private String mcustNo;

        @Schema(description = "처리 결과 메시지")
        private String message;
    }
}
