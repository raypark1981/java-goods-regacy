package hmmbl.pe.pea.service;

import hmmbl.pe.pea.vo.PEAOtcReq;
import hmmbl.pe.pea.vo.PEAOtcResVO;

import javax.servlet.http.HttpServletRequest;

public interface PEAOtcService {

    /** OTC 발급. 난수 OTC 값을 생성해 유효시간과 함께 저장하고 반환한다. */
    PEAOtcResVO.Issue issueOtc(PEAOtcReq.Issue reqVO, HttpServletRequest request) throws Exception;

    /** OTC 검증(사용 처리). 존재/만료/사용여부를 확인하고 정상이면 USE_YN='Y'로 갱신한다. */
    PEAOtcResVO.Verify verifyOtc(PEAOtcReq.Verify reqVO, HttpServletRequest request) throws Exception;
}
