package hmmbl.openapi.otc.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import hmmbl.openapi.otc.service.OtcOpenApiService;
import hmmbl.openapi.otc.vo.OtcOpenApiReq;
import hmmbl.openapi.otc.vo.OtcOpenApiResVO;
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
import java.time.Duration;

/**
 * OTC Open API 게이트웨이 서비스.
 * 실제 발급/검증 로직/DB는 전혀 없음 - API 키 검증 후 hmmbl 내부 API를 그대로 호출만 한다.
 * (실제 분리 시에는 이 클래스와 Controller만 별도 프로젝트로 옮기면 됨)
 */
@Service
public class OtcOpenApiServiceImpl implements OtcOpenApiService {

    private static final Logger logger = LoggerFactory.getLogger(OtcOpenApiServiceImpl.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final String ISSUE_PATH  = "/pe/pea/otcIssue.nhd";
    private static final String VERIFY_PATH = "/pe/pea/otcVerify.hd";

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Value("${openapi.internal.host}")
    private String internalHost;

    // 임시 확인 TODO: 파트너별 키 다건 관리 필요. 지금은 데모용 고정값 하나만 비교한다.
    @Value("${openapi.otc.apikey}")
    private String validApiKey;

    @Override
    public OtcOpenApiResVO.Issue issueOtc(String apiKey, OtcOpenApiReq.Issue reqVO) throws Exception {
        validateApiKey(apiKey);

        JSONObject requestBody = new JSONObject();
        requestBody.put("mcustNo", reqVO.getMcustNo());

        return callInternal(ISSUE_PATH, requestBody, OtcOpenApiResVO.Issue.class);
    }

    @Override
    public OtcOpenApiResVO.Verify verifyOtc(String apiKey, OtcOpenApiReq.Verify reqVO) throws Exception {
        validateApiKey(apiKey);

        JSONObject requestBody = new JSONObject();
        requestBody.put("otcBcdCd", reqVO.getOtcBcdCd());
        requestBody.put("aprvlLedgNo", reqVO.getAprvlLedgNo());
        requestBody.put("apledgPtcno", reqVO.getApledgPtcno());
        requestBody.put("ptcoId", reqVO.getPtcoId());
        requestBody.put("ptcoChId", reqVO.getPtcoChId());
        requestBody.put("crdNo", reqVO.getCrdNo());

        return callInternal(VERIFY_PATH, requestBody, OtcOpenApiResVO.Verify.class);
    }

    private void validateApiKey(String apiKey) {
        if (apiKey == null || !apiKey.equals(validApiKey)) {
            logger.warn("유효하지 않은 API 키로 호출 시도 - apiKey: {}", apiKey);
            throw new IllegalStateException("유효하지 않은 API 키입니다.");
        }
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
