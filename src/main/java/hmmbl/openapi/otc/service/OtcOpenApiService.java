package hmmbl.openapi.otc.service;

import hmmbl.openapi.otc.vo.OtcOpenApiReq;
import hmmbl.openapi.otc.vo.OtcOpenApiResVO;

public interface OtcOpenApiService {

    /** API 키 검증 후 hmmbl 내부 OTC 발급 API를 호출한다. */
    OtcOpenApiResVO.Issue issueOtc(String apiKey, OtcOpenApiReq.Issue reqVO) throws Exception;

    /** API 키 검증 후 hmmbl 내부 OTC 검증 API를 호출한다. */
    OtcOpenApiResVO.Verify verifyOtc(String apiKey, OtcOpenApiReq.Verify reqVO) throws Exception;
}
