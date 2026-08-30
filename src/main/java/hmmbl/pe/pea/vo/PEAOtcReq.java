package hmmbl.pe.pea.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * OTC 바코드 API 요청 DTO 모음.
 */
public class PEAOtcReq {

    @Getter
    @Setter
    public static class Issue extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001")
        private String mcustNo; // 통합고객번호
    }

    @Getter
    @Setter
    public static class Verify extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "75000312345678901234", description = "바코드에서 읽은 OTC 값 (\"750003\"으로 시작하는 20자리 숫자)")
        private String otcBcdCd;

        // 임시 확인 TODO POS/승인서버가 실제로 어떤 필드명·형식으로 내려주는지 원본 전문 확인 필요.
        @Schema(example = "", description = "승인원장번호 (POS 전달값)")
        private String aprvlLedgNo;

        @Schema(example = "", description = "승인원장상세번호 (POS 전달값)")
        private String apledgPtcno;

        @Schema(example = "", description = "참여사ID (POS 전달값)")
        private String ptcoId;

        @Schema(example = "", description = "참여사채널ID (POS 전달값)")
        private String ptcoChId;

        @Schema(example = "", description = "카드번호 (POS 전달값)")
        private String crdNo;
    }
}
