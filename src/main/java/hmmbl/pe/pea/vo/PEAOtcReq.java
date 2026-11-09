package hmmbl.pe.pea.vo;

import com.fasterxml.jackson.annotation.JsonIgnore;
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

        // 아래 3개는 클라이언트 JSON 으로 받지 않는다(@JsonIgnore) - 서비스(issueOtc)가 채운다. 값이 없으면 비워 둔다.
        @JsonIgnore
        private String ptcoId;    // 참여사ID. 요청 헤더 oauserId 의 앞 4자
        @JsonIgnore
        private String ptcoChId;  // 참여사채널ID. 요청 헤더 oauserId 의 5~8번째 자(4자까지)
        @JsonIgnore
        private String crdNo;     // 카드번호. 고객번호(mcustNo)로 카드 마스터(PE_CRD_MST)에서 조회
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
