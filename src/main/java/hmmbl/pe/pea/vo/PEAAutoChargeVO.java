package hmmbl.pe.pea.vo;

import com.fasterxml.jackson.annotation.JsonIgnore;
import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

@Schema(description = "자동충전 결제계좌 등록 정보")
@Getter
@Setter
public class PEAAutoChargeVO extends BaseVo {

    private static final long serialVersionUID = 1L;

    @Schema(description = "통합회원번호", example = "M0000000001")
    private String mcustNo;

    @Schema(description = "토스 customerKey", example = "customer_A1B2C3D4E5F6")
    private String custKey;

    @JsonIgnore  // billingKey 외부 응답 노출 금지
    @Schema(description = "토스 빌링키", hidden = true)
    private String billKey;

    @Schema(description = "은행구분코드", example = "004")
    private String bankGbcd;

    @Schema(description = "계좌순번", example = "1")
    private Integer acntSeq;

    @Schema(description = "계좌번호", hidden = true)
    private String acntNo;

    @Schema(description = "은행명. 목록 조회에서는 은행 코드명(CM_CD_MST BANK_GBCD 의 CD_NM)을 내려주고, 코드를 못 찾으면 저장된 이름", example = "우리은행")
    private String bankAcntNm;

    @Schema(description = "[목록 조회 응답] 은행 로고 파일명 (CM_CD_MST BANK_GBCD 의 CD_MST_1_RMRK). 코드를 못 찾으면 null", example = "woori.png")
    private String imgNm;

    @Schema(description = "[목록 조회 응답] 은행 로고 이미지 경로 (CM_CD_MST BANK_GBCD 의 CD_MST_2_RMRK). 코드를 못 찾으면 null", example = "/upload/images_/bank/woori.png")
    private String imgPath;

    @Schema(description = "등록자ID", example = "M0000000001")
    private String rgstId;

    @Schema(description = "등록자IP", example = "127.0.0.1")
    private String rgstIp;

    @Schema(description = "변경자ID", example = "M0000000001")
    private String chgpId;

    @Schema(description = "변경자IP", example = "127.0.0.1")
    private String chgpIp;

    // ── 목록 조회 조건 (응답에는 채워지지 않는다) ──

    @Schema(description = "[조회 조건] 목록 구분. Y=예약충전 계좌목록(등록순 정렬), 그 외=자동충전 계좌목록(자동충전 1/2순위 먼저)", hidden = true)
    private String rsvChrgYn;

    // ── 계좌 삭제 가능 여부 판단용 플래그 (selectChrgAcntList 에서 계산해서 내려줌) ──

    @Schema(description = "자동충전 사용계좌 여부 (Y=이 계좌가 자동충전 1/2순위로 사용 중이라 삭제 불가)", example = "N")
    private String autoChrgUseYn;

    @Schema(description = "예약충전 사용계좌 여부 (Y=이 계좌가 예약충전에 사용 중이라 삭제 불가)", example = "N")
    private String rsvChrgUseYn;

    /**
     * 삭제 가능 여부. 자동충전/예약충전 어디에도 안 걸려 있으면 "Y".
     * DB 컬럼이 아니라 autoChrgUseYn / rsvChrgUseYn 로부터 파생되는 값이라 getter 로 계산한다.
     */
    @Schema(description = "삭제 가능 여부 (자동/예약충전 어디에도 안 걸려 있으면 Y)", example = "Y")
    public String getDeletableYn() {
        boolean inUse = "Y".equals(autoChrgUseYn) || "Y".equals(rsvChrgUseYn);
        return inUse ? "N" : "Y";
    }
}
