package hmmbl.pe.pea.web;

import hmfrnt.web.BaseController;
import hmfrnt.web.ResultData;
import hmmbl.pe.pea.service.PEAPrepPointService;
import hmmbl.pe.pea.vo.PEAPrepPointReq;
import hmmbl.pe.pea.vo.PEAPrepPointResVO;
import hmmbl.pe.util.PELoginCustUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * 선불충전 내역 Controller.
 */
@Tag(name = "선불충전 내역", description = "충전 내역/충전 취소 조회 API")
@Controller
@RequestMapping("/pe/pea")
@RequiredArgsConstructor
public class PEAPrepPointController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(PEAPrepPointController.class);

    private final PEAPrepPointService peaPrepPointService;

    /** 충전 취소 완료 여부 조회. */
    @Operation(summary = "충전 취소 완료 여부 조회", description = "충전승인번호로 해당 충전이 취소 완료되었는지(적립취소 행 존재 여부) 조회한다.")
    @RequestMapping(value = "/chrgCnclInquiry.shd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEAPrepPointResVO.CnclInquiry> selectChrgCnclYn(@RequestBody PEAPrepPointReq.CnclInquiry reqVO) {
        // 회원번호는 요청이 아니라 로그인 정보(세션)에서 받는다.
        reqVO.setMcustNo(PELoginCustUtil.getMcustNo());
        try {
            return ResultData.success(peaPrepPointService.selectChrgCnclYn(reqVO));
        } catch (Exception e) {
            logger.error("충전 취소 완료 여부 조회 실패 - mcustNo: {}, alcoChrgAprvlNo: {}",
                    reqVO.getMcustNo(), reqVO.getAlcoChrgAprvlNo(), e);
            return ResultData.fail(e.getMessage());
        }
    }
}
