package hmmbl.pe.pea.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * OTC 바코드 API 응답 DTO 모음. 엔드포인트별로 실제 내려주는 필드만 나눠서 Swagger 문서에
 * 불필요한 필드가 노출되지 않게 한다.
 */
public class PEAOtcResVO {

    @Schema(description = "OTC 발급 응답")
    @Getter
    @Setter
    public static class Issue extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "통합회원번호", example = "M0000000001")
        private String mcustNo;

        @Schema(description = "OTC 값 (바코드에 그대로 인코딩). \"750003\"으로 시작하는 20자리 숫자", example = "75000312345678901234")
        private String otcBcdCd;

        @Schema(description = "유효종료일시 (yyyyMMddHHmmss)", example = "20260823141000")
        private String vlidEndDtm;
    }

    @Schema(description = "OTC 검증 응답")
    @Getter
    @Setter
    public static class Verify extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "통합회원번호", example = "M0000000001")
        private String mcustNo;

        @Schema(description = "처리 결과 메시지")
        private String message;
    }
}
