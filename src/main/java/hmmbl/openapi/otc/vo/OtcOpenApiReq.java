package hmmbl.openapi.otc.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * OTC Open API 요청 DTO 모음. 파트너에게 공개하는 스펙.
 * 임시 확인 TODO: 지금은 내부(hmmbl) 필드명을 그대로 노출. 실제 파트너향 스펙은 별도 확정 필요.
 */
public class OtcOpenApiReq {

    @Getter
    @Setter
    public static class Issue extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001")
        private String mcustNo;
    }

    @Getter
    @Setter
    public static class Verify extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "75000312345678901234")
        private String otcBcdCd;

        @Schema(example = "")
        private String aprvlLedgNo;

        @Schema(example = "")
        private String apledgPtcno;

        @Schema(example = "")
        private String ptcoId;

        @Schema(example = "")
        private String ptcoChId;

        @Schema(example = "")
        private String crdNo;
    }
}
