package hmmbl.pe.pea.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * 선불충전 내역 API 응답 DTO 모음.
 */
public class PEAPrepPointResVO {

    @Schema(description = "충전 취소 완료 여부 조회 응답")
    @Getter
    @Setter
    public static class CnclInquiry extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "충전승인번호", example = "30001234")
        private String alcoChrgAprvlNo;

        @Schema(description = "취소 완료 여부 (Y: 취소됨, N: 취소 안 됨)", example = "Y")
        private String cnclYn;
    }
}
