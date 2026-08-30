package hmmbl.pe.pea.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * 포인트 유형(우선순위) 선택지 + 고객 선택 여부 VO.
 * CM_CSF_CD_MST/CM_CD_MST의 PNT_TYPE_GBCD 코드값 목록에, 고객의 현재 선택값을 표시한 결과.
 */
@Schema(description = "포인트 사용 우선순위 선택지")
@Getter
@Setter
public class PEAPntPriorityVO extends BaseVo {

    private static final long serialVersionUID = 1L;

    @Schema(description = "포인트유형구분코드", example = "01")
    private String pntTypeGbcd;

    @Schema(description = "포인트유형명", example = "일반")
    private String pntTypeNm;

    @Schema(description = "고객의 현재 선택 여부 (Y/N)", example = "Y")
    private String selectedYn;
}
