package hmmbl.pe.pea.vo;

import hmfrnt.web.BaseVo;
import lombok.Getter;
import lombok.Setter;

/**
 * AP_CUST_OTC_CRE_HIS (고객 OTC 생성 이력) VO.
 * PK: MCUST_NO + OTC_CRE_SEQ
 */
@Getter
@Setter
public class PEAOtcCreHisVO extends BaseVo {

    private static final long serialVersionUID = 1L;

    private String mcustNo;        // 통합고객번호
    private Integer otcCreSeq;     // OTC생성순번

    private String otcBcdCd;       // OTC번호 (바코드 인코딩값, 난수)
    private String issuDtm;        // 발급일시
    private String vlidEndDtm;     // 유효종료일시
    private String useYn;          // 사용여부 (Y/N)
    private String useDtm;         // 사용일시

    // POS 호출 시 전달받아 그대로 저장하는 값들 (검증/사용 처리 시점에 채워짐)
    private String aprvlLedgNo;    // 승인원장번호
    private String apledgPtcno;    // 승인원장상세번호
    private String ptcoId;         // 참여사ID
    private String ptcoChId;       // 참여사채널ID
    private String crdNo;          // 카드번호

    private String rgstId;         // 등록자ID
    private String rgstIp;         // 등록자IP
    private String regDtm;         // 등록일시
    private String chgpId;         // 변경자ID
    private String chgpIp;         // 변경자IP
    private String chgDtm;         // 변경일시
}
