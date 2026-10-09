package hmmbl.pe.pea.web;

import hmmbl.pe.pea.service.PEAPtcoOrderSheetService;
import hmmbl.pe.pea.vo.PEAPtcoOrderSheetReq;
import hmmbl.pe.pea.vo.PEAPtcoOrderSheetResVO;
import hmfrnt.web.BaseController;
import hmfrnt.web.ResultData;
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
 * 참여사(제휴사) 주문서 연동정보 Controller (내부 API).
 *
 * <p><b>왜 만들었나:</b> 외부 제휴사 주문서 화면의 "포인트/상품권/마일리지" 영역(가용포인트, 자동충전 ON/OFF,
 * 연동계좌, 캠페인 배너)을 그리려면 제휴사가 H.Point 쪽 값을 조회해야 한다. 그 값을 한 번에 모아서 내려주는
 * 내부 API다. 제휴사는 이 API를 직접 호출하지 않고, API 키/참여사 검증을 하는 Open API 게이트웨이
 * ({@code hmmbl.openapi.ordersheet.web.OrderSheetOpenApiController})를 통해서만 호출한다.
 * (OTC 발급/검증의 {@code PEAOtcController} + {@code OtcOpenApiController} 구조와 같은 패턴)
 *
 * <p>가용포인트/자동충전/연동계좌는 기존 테이블(AP_CUST_PNT_INF, 자동충전 신청내역, 충전계좌)에서 조회하고,
 * 캠페인 배너만 아직 하드코딩이다.
 */
@Tag(name = "참여사 주문서 연동", description = "제휴사 주문서 화면에 필요한 연동정보 조회 (내부 API)")
@Controller
@RequestMapping("/pe/pea")
@RequiredArgsConstructor
public class PEAPtcoOrderSheetController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(PEAPtcoOrderSheetController.class);

    private final PEAPtcoOrderSheetService peaPtcoOrderSheetService;

    /** 참여사 주문서 연동정보 조회. */
    @Operation(summary = "참여사 주문서 연동정보 조회", description = "가용포인트, 자동충전 ON/OFF, 연동계좌(끝 4자리), 캠페인 배너를 반환한다.")
    @RequestMapping(value = "/ptcoOrderSheetInfo.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEAPtcoOrderSheetResVO.Info> getOrderSheetInfo(@RequestBody PEAPtcoOrderSheetReq.Info reqVO) {
        try {
            ResultData<PEAPtcoOrderSheetResVO.Info> result = ResultData.success(peaPtcoOrderSheetService.getOrderSheetInfo(reqVO));
            return result;
        } catch (Exception e) {
            logger.error("참여사 주문서 연동정보 조회 실패 - mcustNo: {}, ptcoId: {}", reqVO.getMcustNo(), reqVO.getPtcoId(), e);
            ResultData<PEAPtcoOrderSheetResVO.Info> result = ResultData.fail(e.getMessage());
            return result;
        }
    }
}
