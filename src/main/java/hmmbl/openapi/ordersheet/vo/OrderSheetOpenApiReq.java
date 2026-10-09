package hmmbl.openapi.ordersheet.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * 참여사 주문서 Open API 요청 DTO 모음. 파트너에게 공개하는 스펙.
 *
 * <p>인증 정보(client id / client secret)는 body가 아니라 HTTP 헤더로 받는다 (Controller 참고).
 * body에는 비밀이 아닌 일반 값(참여사ID, 채널ID, 회원번호)만 둔다.
 */
public class OrderSheetOpenApiReq {

    @Getter
    @Setter
    public static class Info extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "참여사ID (H.Point에서 제공한 값, 인증 정보에 등록된 참여사와 일치해야 함)", example = "999")
        private String ptcoId;

        @Schema(description = "참여사채널ID", example = "999")
        private String ptcoChId;

        @Schema(description = "통합회원번호", example = "TEST0001")
        private String mcustNo;
    }
}
