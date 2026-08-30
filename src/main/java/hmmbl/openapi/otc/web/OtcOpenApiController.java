package hmmbl.openapi.otc.web;

import hmmbl.openapi.otc.service.OtcOpenApiService;
import hmmbl.openapi.otc.vo.OtcOpenApiReq;
import hmmbl.openapi.otc.vo.OtcOpenApiResVO;
import hmfrnt.web.ResultData;
import hmfrnt.web.BaseController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * OTC 파트너 Open API 게이트웨이 Controller.
 * 실제 발급/검증 로직은 없음 - API 키 확인 후 hmmbl 내부 API를 호출만 하는 얇은 창구.
 * (실제로는 별도 Open API 프로젝트로 분리될 대상. 여기선 패턴 시연용으로 같은 저장소에 둠)
 */
@Tag(name = "OTC Open API", description = "외부 파트너용 OTC 발급/검증 게이트웨이")
@Controller
@RequestMapping("/openapi/otc")
@RequiredArgsConstructor
public class OtcOpenApiController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(OtcOpenApiController.class);

    private final OtcOpenApiService otcOpenApiService;

    /** OTC 발급 (파트너용). */
    @Operation(summary = "OTC 발급 (파트너용)", description = "API 키 확인 후 hmmbl 내부 OTC 발급 API를 호출한다.")
    @RequestMapping(value = "/issue", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<OtcOpenApiResVO.Issue> issueOtc(
            @Parameter(description = "파트너 API 키") @RequestHeader("X-API-KEY") String apiKey,
            @RequestBody OtcOpenApiReq.Issue reqVO) {
        try {
            ResultData<OtcOpenApiResVO.Issue> result = ResultData.success(otcOpenApiService.issueOtc(apiKey, reqVO));
            return result;
        } catch (Exception e) {
            logger.error("OTC 발급(Open API) 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
            ResultData<OtcOpenApiResVO.Issue> result = ResultData.fail(e.getMessage());
            return result;
        }
    }

    /** OTC 검증 (파트너용). */
    @Operation(summary = "OTC 검증 (파트너용)", description = "API 키 확인 후 hmmbl 내부 OTC 검증 API를 호출한다.")
    @RequestMapping(value = "/verify", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<OtcOpenApiResVO.Verify> verifyOtc(
            @Parameter(description = "파트너 API 키") @RequestHeader("X-API-KEY") String apiKey,
            @RequestBody OtcOpenApiReq.Verify reqVO) {
        try {
            ResultData<OtcOpenApiResVO.Verify> result = ResultData.success(otcOpenApiService.verifyOtc(apiKey, reqVO));
            return result;
        } catch (Exception e) {
            logger.error("OTC 검증(Open API) 실패 - otcBcdCd: {}", reqVO.getOtcBcdCd(), e);
            ResultData<OtcOpenApiResVO.Verify> result = ResultData.fail(e.getMessage());
            return result;
        }
    }
}
