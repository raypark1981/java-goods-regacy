package hmmbl.pe.pea.web;

import hmmbl.pe.pea.service.PEAOtcService;
import hmmbl.pe.pea.vo.PEAOtcReq;
import hmmbl.pe.pea.vo.PEAOtcResVO;
import hmfrnt.web.ResultData;
import hmfrnt.web.BaseController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseBody;

import javax.servlet.http.HttpServletRequest;

/**
 * OTC 바코드 Controller.
 */
@Tag(name = "OTC 바코드", description = "다이나믹 바코드용 OTC 발급/검증 API")
@Controller
@RequestMapping("/pe/pea")
@RequiredArgsConstructor
public class PEAOtcController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(PEAOtcController.class);

    private final PEAOtcService peaOtcService;

    /** OTC 발급. */
    @Operation(summary = "OTC 발급", description = "고객에게 발급할 일회용 OTC 값과 유효종료일시를 반환한다.")
    @RequestMapping(value = "/otcIssue.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEAOtcResVO.Issue> issueOtc(@RequestBody PEAOtcReq.Issue reqVO, HttpServletRequest request) {
        try {
            ResultData<PEAOtcResVO.Issue> result = ResultData.success(peaOtcService.issueOtc(reqVO, request));
            return result;
        } catch (Exception e) {
            logger.error("OTC 발급 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
            ResultData<PEAOtcResVO.Issue> result = ResultData.fail(e.getMessage());
            return result;
        }
    }

    /** OTC 검증(사용 처리). POS/승인서버가 바코드에서 읽은 OTC 값으로 호출한다. */
    @Operation(summary = "OTC 검증", description = "OTC 값의 존재/만료/사용여부를 확인하고 정상이면 사용 처리한다.")
    @RequestMapping(value = "/otcVerify.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEAOtcResVO.Verify> verifyOtc(@RequestBody PEAOtcReq.Verify reqVO, HttpServletRequest request) {
        try {
            ResultData<PEAOtcResVO.Verify> result = ResultData.success(peaOtcService.verifyOtc(reqVO, request));
            return result;
        } catch (Exception e) {
            logger.error("OTC 검증 실패 - otcBcdCd: {}", reqVO.getOtcBcdCd(), e);
            ResultData<PEAOtcResVO.Verify> result = ResultData.fail(e.getMessage());
            return result;
        }
    }
}
