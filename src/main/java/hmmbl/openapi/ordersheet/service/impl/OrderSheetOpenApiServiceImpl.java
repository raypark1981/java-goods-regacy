package hmmbl.openapi.ordersheet.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import hmmbl.openapi.ordersheet.service.OrderSheetOpenApiService;
import hmmbl.openapi.ordersheet.service.dao.OrderSheetOpenApiDAO;
import hmmbl.openapi.ordersheet.vo.OrderSheetAutoChrgVO;
import hmmbl.openapi.ordersheet.vo.OrderSheetOpenApiReq;
import hmmbl.openapi.ordersheet.vo.OrderSheetOpenApiResVO;
import lombok.RequiredArgsConstructor;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Collections;
import java.util.List;

/**
 * 참여사 주문서 Open API 게이트웨이 서비스.
 * client id/secret과 참여사ID를 검증한 뒤, 주문서 연동정보를 두 가지 방식 중 하나로 조회한다.
 * 어느 방식을 쓸지는 {@code openapi.ordersheet.source} 설정으로 고르고, 둘 다 같은 응답을 돌려준다.
 *
 * <ul>
 *   <li><b>internal</b> (기본): hmmbl 내부 API({@code /pe/pea/ptcoOrderSheetInfo.nhd})를 HTTP로 한 번 더 호출한다.
 *       ({@link #callInternal} 예제. OtcOpenApiServiceImpl과 같은 방식) Open API 프로젝트가 DB에 직접 붙지 않을 때 쓴다.</li>
 *   <li><b>db</b>: 이 서비스가 DB를 직접 조회한다. ({@link #selectOrderSheetInfoFromDb} 예제 + OrderSheetOpenApiDAO)
 *       Open API 프로젝트에서 DB에 바로 붙을 수 있을 때 쓴다. 내부 API를 한 번 더 거치지 않는다.</li>
 * </ul>
 *
 * <p>실제로는 한 가지 방식만 쓰게 될 것이다. internal만 쓰면 DB 직접 조회 함수/DAO/매퍼 XML을 지우고,
 * db만 쓰면 callInternal 관련 코드를 지우면 된다.
 * 주의: db 방식은 내부 서비스({@code PEAPtcoOrderSheetServiceImpl})와 응답 조립 로직(계좌 끝 4자리, 캠페인 하드코딩)이
 * 겹친다. 이 로직을 어느 쪽이 갖느냐는 DB 접근을 어디에 두는지에 따라 정해진다.
 */
@Service
@RequiredArgsConstructor
public class OrderSheetOpenApiServiceImpl implements OrderSheetOpenApiService {

    private static final Logger logger = LoggerFactory.getLogger(OrderSheetOpenApiServiceImpl.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final String ORDER_SHEET_INFO_PATH = "/pe/pea/ptcoOrderSheetInfo.nhd";

    private static final String SOURCE_INTERNAL = "internal";
    private static final String SOURCE_DB = "db";

    // 임시 확인 TODO 캠페인(추가적립 배너)이 어디서 내려오는 값인지 아직 몰라서 하드코딩. (db 방식에서만 사용)
    private static final String DUMMY_CAMP_MSG = "h.point 5만원 이상 충전 시 5% 추가적립";
    private static final String DUMMY_CAMP_PERIOD = "6/14~6/20";

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private final OrderSheetOpenApiDAO orderSheetOpenApiDAO;

    @Value("${openapi.internal.host}")
    private String internalHost;

    // 조회 방식: internal(내부 API HTTP 호출) / db(DB 직접 조회). 설정이 없으면 internal.
    @Value("${openapi.ordersheet.source:internal}")
    private String source;

    // 임시 확인 TODO: H.Point가 발급해 주는 참여사별 client id/secret을 다건 관리해야 한다.
    // 지금은 데모용 고정값 하나만 비교한다. (OTC 게이트웨이의 openapi.otc.apikey와 같은 임시 방식)
    @Value("${openapi.ordersheet.clientid}")
    private String validClientId;

    @Value("${openapi.ordersheet.clientsecret}")
    private String validClientSecret;

    // 위 client id가 발급된 참여사ID. 요청 body의 ptcoId와 일치해야 한다.
    @Value("${openapi.ordersheet.ptcoid}")
    private String validPtcoId;

    @Override
    public OrderSheetOpenApiResVO.Info getOrderSheetInfo(String clientId, String clientSecret,
            OrderSheetOpenApiReq.Info reqVO) throws Exception {
        validateClient(clientId, clientSecret);
        validatePtcoId(reqVO.getPtcoId());

        if (SOURCE_DB.equals(source)) {
            return selectOrderSheetInfoFromDb(reqVO);
        }
        if (SOURCE_INTERNAL.equals(source)) {
            return selectOrderSheetInfoFromInternalApi(reqVO);
        }
        throw new IllegalStateException("지원하지 않는 조회 방식 설정입니다. (openapi.ordersheet.source: " + source + ")");
    }

    /** 방식 1 (source=internal): hmmbl 내부 API를 HTTP로 호출한다. */
    private OrderSheetOpenApiResVO.Info selectOrderSheetInfoFromInternalApi(OrderSheetOpenApiReq.Info reqVO) throws Exception {
        JSONObject requestBody = new JSONObject();
        requestBody.put("mcustNo", reqVO.getMcustNo());
        requestBody.put("ptcoId", reqVO.getPtcoId());
        requestBody.put("ptcoChId", reqVO.getPtcoChId());

        return callInternal(ORDER_SHEET_INFO_PATH, requestBody, OrderSheetOpenApiResVO.Info.class);
    }

    /**
     * 방식 2 (source=db): 이 서비스가 DB를 직접 조회해서 응답을 조립한다. (내부 API 호출 없음)
     * 가용포인트/자동충전/1순위 계좌는 DB에서, 캠페인 배너는 아직 하드코딩이다.
     */
    private OrderSheetOpenApiResVO.Info selectOrderSheetInfoFromDb(OrderSheetOpenApiReq.Info reqVO) {
        String mcustNo = reqVO.getMcustNo();
        logger.debug("selectOrderSheetInfoFromDb start - mcustNo: {}, ptcoId: {}", mcustNo, reqVO.getPtcoId());

        if (isBlank(mcustNo)) {
            throw new IllegalArgumentException("통합회원번호는 필수입니다.");
        }
        if (orderSheetOpenApiDAO.selectCustExists(mcustNo) == null) {
            logger.warn("존재하지 않는 고객 - mcustNo: {}", mcustNo);
            throw new IllegalStateException("존재하지 않는 고객입니다.");
        }

        // 가용포인트: 고객 행이 없으면(포인트 이력 없음) 0으로 내려준다.
        Integer avlbPnt = orderSheetOpenApiDAO.selectAvlbPnt(mcustNo);

        // 자동충전: 설정 이력이 없거나 AUTO_CHRG_YN이 'Y'가 아니면 OFF.
        OrderSheetAutoChrgVO autoChrgVO = orderSheetOpenApiDAO.selectAutoChrg(mcustNo);
        boolean isAutoChrgOn = autoChrgVO != null && "Y".equals(autoChrgVO.getAutoChrgYn());

        OrderSheetOpenApiResVO.Info resVO = new OrderSheetOpenApiResVO.Info();
        resVO.setMcustNo(mcustNo);
        resVO.setAvlbPnt(avlbPnt == null ? 0 : avlbPnt);
        resVO.setAutoChrgYn(isAutoChrgOn ? "Y" : "N");
        if (isAutoChrgOn) {
            resVO.setLinkAcnt(buildLinkAcnt(autoChrgVO));
        }
        resVO.setCampYn("Y");
        resVO.setCampList(buildDummyCampList());

        logger.info("주문서 연동정보 조회 완료(DB 직접) - mcustNo: {}, ptcoId: {}, autoChrgYn: {}",
                mcustNo, reqVO.getPtcoId(), resVO.getAutoChrgYn());
        return resVO;
    }

    /** 연동계좌 = 자동충전 1순위 계좌. 외부로 나가는 값이라 계좌번호 전체는 내려주지 않고 끝 4자리만 내려준다. */
    private OrderSheetOpenApiResVO.LinkAcnt buildLinkAcnt(OrderSheetAutoChrgVO autoChrgVO) {
        if (autoChrgVO.getBankAcntNm() == null) {
            return null;
        }

        OrderSheetOpenApiResVO.LinkAcnt linkAcnt = new OrderSheetOpenApiResVO.LinkAcnt();
        linkAcnt.setBankAcntNm(autoChrgVO.getBankAcntNm());
        linkAcnt.setAcntNoLast4(extractLast4(autoChrgVO.getAcntNo()));
        return linkAcnt;
    }

    private String extractLast4(String acntNo) {
        if (acntNo == null || acntNo.isEmpty()) {
            return null;
        }
        return acntNo.length() <= 4 ? acntNo : acntNo.substring(acntNo.length() - 4);
    }

    private List<OrderSheetOpenApiResVO.Camp> buildDummyCampList() {
        OrderSheetOpenApiResVO.Camp camp = new OrderSheetOpenApiResVO.Camp();
        camp.setCampMsg(DUMMY_CAMP_MSG);
        camp.setCampPeriod(DUMMY_CAMP_PERIOD);
        return Collections.singletonList(camp);
    }

    /**
     * 헤더로 받은 client id/secret 검증.
     * id와 secret 중 무엇이 틀렸는지 알려주지 않도록 같은 메시지를 쓰고, secret은 로그에 남기지 않는다.
     */
    private void validateClient(String clientId, String clientSecret) {
        if (isBlank(clientId) || isBlank(clientSecret)) {
            throw new IllegalStateException("인증 헤더(X-CLIENT-ID, X-CLIENT-SECRET)가 필요합니다.");
        }

        boolean isIdMatched = isSameValue(clientId, validClientId);
        boolean isSecretMatched = isSameValue(clientSecret, validClientSecret);

        if (!(isIdMatched && isSecretMatched)) {
            logger.warn("유효하지 않은 클라이언트 인증 정보로 호출 시도 - clientId: {}", clientId);
            throw new IllegalStateException("유효하지 않은 클라이언트 인증 정보입니다.");
        }
    }

    /** 요청의 참여사ID가 인증된 client에 발급된 참여사ID와 같은지 확인한다. (다른 참여사 이름으로 조회하는 것을 막기 위함) */
    private void validatePtcoId(String ptcoId) {
        if (isBlank(ptcoId)) {
            throw new IllegalArgumentException("참여사ID(ptcoId)는 필수입니다.");
        }
        if (!validPtcoId.equals(ptcoId)) {
            logger.warn("인증 정보와 다른 참여사ID로 호출 시도 - ptcoId: {}", ptcoId);
            throw new IllegalStateException("인증 정보에 등록된 참여사ID와 다릅니다.");
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /** 비밀값 비교는 일치하는 앞부분 길이로 시간 차이가 나지 않도록 MessageDigest.isEqual(상수 시간 비교)을 쓴다. */
    private boolean isSameValue(String inputValue, String validValue) {
        return MessageDigest.isEqual(
                inputValue.getBytes(StandardCharsets.UTF_8),
                validValue.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * hmmbl 내부 API를 호출하고, ResultData({result, message, data}) 포맷의 응답을
     * 파싱해서 data 부분을 targetClass로 변환해 반환한다.
     */
    private <T> T callInternal(String path, JSONObject requestBody, Class<T> targetClass) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(internalHost + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody.toJSONString(), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        JSONObject responseBody = (JSONObject) new JSONParser().parse(response.body());
        String result = (String) responseBody.get("result");

        if (!"SUCCESS".equals(result)) {
            String message = (String) responseBody.get("message");
            logger.warn("내부 API 호출 실패 - path: {}, message: {}", path, message);
            throw new IllegalStateException(message == null ? "내부 API 호출에 실패했습니다." : message);
        }

        Object data = responseBody.get("data");
        return OBJECT_MAPPER.convertValue(data, targetClass);
    }
}
