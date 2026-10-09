package hmmbl.openapi.ordersheet.web;

import hmmbl.openapi.ordersheet.service.OrderSheetOpenApiService;
import hmmbl.openapi.ordersheet.vo.OrderSheetOpenApiReq;
import hmmbl.openapi.ordersheet.vo.OrderSheetOpenApiResVO;
import hmfrnt.web.BaseController;
import hmfrnt.web.ResultData;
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
 * 참여사(제휴사) 주문서 Open API 게이트웨이 Controller.
 *
 * <p><b>왜 만들었나:</b> 외부 제휴사 주문서 화면의 "포인트/상품권/마일리지" 영역을 그리는 데 필요한 값
 * (가용포인트, 자동충전 ON/OFF, 연동계좌, 캠페인 배너)을 제휴사가 조회할 수 있게 열어주는 창구다.
 * 인증 확인 후 주문서 연동정보를 조회하는 방식은 설정({@code openapi.ordersheet.source})으로 고른다.
 * internal이면 hmmbl 내부 API({@code /pe/pea/ptcoOrderSheetInfo.nhd})를 HTTP로 호출하고
 * ({@code OtcOpenApiController}와 같은 패턴), db이면 이 Open API가 DB를 직접 조회한다.
 * 자세한 내용은 {@code OrderSheetOpenApiServiceImpl} 참고.
 *
 * <p><b>파라미터를 어디로 받는가:</b>
 * <ul>
 *   <li>헤더: {@code X-CLIENT-ID}, {@code X-CLIENT-SECRET} - H.Point가 제공하는 OAuth client id/secret.
 *       secret은 URL(쿼리스트링)이나 body에 두면 접속 로그/브라우저 기록에 남을 수 있어 헤더로 받는다.</li>
 *   <li>body: {@code ptcoId}(참여사ID), {@code ptcoChId}(참여사채널ID), {@code mcustNo}(회원번호) - 비밀이 아닌 일반 값.
 *       {@code ptcoId}는 인증된 client에 발급된 참여사ID와 같아야 한다.</li>
 * </ul>
 *
 * <p>H.Point가 토큰 방식(access token)으로 제공하면 헤더 두 개 대신 {@code Authorization: Bearer ...}를 받아
 * 토큰을 검증하는 식으로 서비스의 validateClient 부분만 바꾸면 된다.
 *
 * <p>제휴사 <b>서버</b>가 호출하는 API라서 {@code @CrossOrigin}은 열지 않았다. (브라우저에서 직접 호출하면
 * client secret이 화면 코드에 노출되므로 그렇게 쓰면 안 된다)
 */
@Tag(name = "참여사 주문서 Open API", description = "외부 제휴사용 주문서 연동정보 조회 게이트웨이")
@Controller
@RequestMapping("/openapi/ordersheet")
@RequiredArgsConstructor
public class OrderSheetOpenApiController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(OrderSheetOpenApiController.class);

    private final OrderSheetOpenApiService orderSheetOpenApiService;

    /** 주문서 연동정보 조회 (제휴사용). */
    @Operation(summary = "주문서 연동정보 조회 (제휴사용)",
            description = "client id/secret(헤더)과 참여사ID(body) 확인 후 hmmbl 내부 주문서 연동정보 API를 호출한다.")
    @RequestMapping(value = "/info", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<OrderSheetOpenApiResVO.Info> getOrderSheetInfo(
            @Parameter(description = "H.Point가 발급한 OAuth client id")
            @RequestHeader(value = "X-CLIENT-ID", required = false) String clientId,
            @Parameter(description = "H.Point가 발급한 OAuth client secret")
            @RequestHeader(value = "X-CLIENT-SECRET", required = false) String clientSecret,
            @RequestBody OrderSheetOpenApiReq.Info reqVO) {
        try {
            ResultData<OrderSheetOpenApiResVO.Info> result =
                    ResultData.success(orderSheetOpenApiService.getOrderSheetInfo(clientId, clientSecret, reqVO));
            return result;
        } catch (Exception e) {
            logger.error("주문서 연동정보 조회(Open API) 실패 - ptcoId: {}, mcustNo: {}", reqVO.getPtcoId(), reqVO.getMcustNo(), e);
            ResultData<OrderSheetOpenApiResVO.Info> result = ResultData.fail(e.getMessage());
            return result;
        }
    }
}
