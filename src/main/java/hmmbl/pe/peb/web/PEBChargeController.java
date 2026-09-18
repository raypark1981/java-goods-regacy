package hmmbl.pe.peb.web;

import hmmbl.pe.peb.service.PEBChargeService;
import hmmbl.pe.peb.vo.PEBChargeReq;
import hmmbl.pe.peb.vo.PEBChargeResVO;
import hmfrnt.web.BaseController;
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
 * 포인트충전 홈페이지 화면(충전방법) Controller.
 *
 * <p><b>왜 만들었나:</b> {@code nextjs-approuter} 저장소의 {@code src/app/charge/page.tsx}
 * (H.Point "포인트 충전하기" 화면을 참고한 Next.js 프로토타입)에서 화면에 필요한 데이터를
 * 실제 API 응답 모양으로 확인해보기 위해 만든 더미 API다. DB/세션 연동은 아직 없고,
 * {@link hmmbl.pe.peb.service.impl.PEBChargeServiceImpl}에 하드코딩된 값을 그대로 내려준다.
 *
 * <p><b>2026-09 변경</b>: 회사 실소스(waslog_mobile) 캡처 기준으로 응답 모양을 재구성하고,
 * 프론트(nextjs-approuter)가 서버 컴포넌트 fetch가 아니라 클라이언트(axios POST)로 직접
 * 호출하는 구조로 바뀌면서 이 API도 GET → POST로 변경함. 응답도 {@link hmfrnt.web.ResultData}
 * 래핑이 아니라 실캡처 그대로인 {@code {code, data}} 모양으로 직접 반환함.
 *
 * <p>로컬에서 Next.js 개발서버(http://localhost:3000)가 이 API(http://localhost:8080/mmall/...)를
 * 바로 호출해볼 수 있도록 {@link CrossOrigin}을 열어뒀다. 운영에서는 게이트웨이/프록시 설정으로
 * 대체되어야 하므로 그대로 배포하지 않는다.
 */
@Tag(name = "포인트충전 홈페이지", description = "충전방법 화면(결제 충전하기 카드) 더미 API")
@Controller
@RequestMapping("/pe/peb")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:3000")
public class PEBChargeController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(PEBChargeController.class);

    private final PEBChargeService pebChargeService;

    /** 충전방법 화면 초기 로딩용 더미 데이터 조회. 클라이언트(axios)가 POST로 직접 호출한다. */
    @Operation(summary = "충전방법 목록 조회", description = "약관/배너/PG clientKey/결제수단별 혜택/보유·충전가능포인트 등 충전방법 화면 초기 데이터를 반환한다.")
    @RequestMapping(value = "/chargeWebInfo.nhd", method = RequestMethod.POST)
    @ResponseBody
    public PEBChargeResVO.ChargeWebInfoRes getChargeWebInfo(@RequestBody(required = false) PEBChargeReq.ChargeWebInfo reqVO) {
        try {
            String deviceType = reqVO != null ? reqVO.getDeviceType() : null;
            return pebChargeService.getChargeWebInfo(deviceType);
        } catch (Exception e) {
            logger.error("충전방법 목록 조회 실패", e);
            PEBChargeResVO.ChargeWebInfoRes failRes = new PEBChargeResVO.ChargeWebInfoRes();
            failRes.setCode("9999");
            return failRes;
        }
    }
}
