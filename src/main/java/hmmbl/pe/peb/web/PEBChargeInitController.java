package hmmbl.pe.peb.web;

import hmmbl.pe.util.PELoginCustUtil;
import hmfrnt.web.BaseController;
import hmfrnt.web.ResultData;
import hmmbl.pe.peb.service.PEBChargeInitService;
import hmmbl.pe.peb.vo.PEBChargeInitReq;
import hmmbl.pe.peb.vo.PEBChargeInitResVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * 충전 화면(nextjs-approuter 의 {@code /pay/rechargePay}) 초기 설정값 Controller.
 *
 * <p>화면에 하드코딩돼 있던 충전 가능 금액/현재 잔액/배너/연동계좌/유의사항을
 * 화면이 열릴 때 한 번에 받아가게 하는 더미 API다. 값은 고정이고, 회사에서 실제 조회 로직으로 채운다.
 *
 * <p>로컬 Next.js 개발서버(http://localhost:3000)가 바로 호출할 수 있게 {@link CrossOrigin}을 열어뒀다.
 * 프로토타입 전용이므로 그대로 운영에 배포하지 않는다.
 */
@Tag(name = "충전 화면 초기값", description = "충전 화면(/pay/rechargePay) 초기 설정값 더미 API")
@Controller
@RequestMapping("/pe/peb")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:3000")
public class PEBChargeInitController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(PEBChargeInitController.class);

    private final PEBChargeInitService pebChargeInitService;

    /** 충전 화면 초기 설정값 조회. */
    @Operation(summary = "충전 화면 초기 설정값 조회", description = "충전 가능 금액/현재 잔액/추가혜택 배너/연동계좌/유의사항을 한 번에 반환한다.")
    @RequestMapping(value = "/chargeInit.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEBChargeInitResVO.Init> getChargeInit(@RequestBody PEBChargeInitReq.Init reqVO) {
        // 회원번호는 요청이 아니라 로그인 정보(세션)에서 받는다. 요청 본문의 mcustNo 는 무시한다.
        String mcustNo = PELoginCustUtil.getMcustNo();
        try {
            return ResultData.success(pebChargeInitService.getChargeInit(mcustNo));
        } catch (Exception e) {
            logger.error("충전 화면 초기 설정값 조회 실패 - mcustNo: {}", mcustNo, e);
            return ResultData.fail(e.getMessage());
        }
    }
}
