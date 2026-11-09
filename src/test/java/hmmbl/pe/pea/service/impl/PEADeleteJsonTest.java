package hmmbl.pe.pea.service.impl;

import com.sun.net.httpserver.HttpServer;
import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.service.dao.PEAOtcDAO;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** deleteJson 이 실제로 DELETE 요청(Authorization 헤더, 본문 없음)을 보내고, 응답 모양별로 올바르게 돌려주는지 로컬 HTTP 서버로 확인한다. */
public class PEADeleteJsonTest {

    private HttpServer server;
    private String baseUrl;
    private final AtomicReference<String> receivedMethod = new AtomicReference<>();
    private final AtomicReference<String> receivedAuth = new AtomicReference<>();
    private final AtomicReference<String> receivedPath = new AtomicReference<>();
    private volatile int respStatus;
    private volatile String respBody;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            receivedMethod.set(exchange.getRequestMethod());
            receivedAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            receivedPath.set(exchange.getRequestURI().getRawPath());
            byte[] out = respBody.getBytes(StandardCharsets.UTF_8);
            if (out.length == 0) {
                exchange.sendResponseHeaders(respStatus, -1);   // 본문 없음
            } else {
                exchange.sendResponseHeaders(respStatus, out.length);
                exchange.getResponseBody().write(out);
            }
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private PEAAutoChargeServiceImpl service() {
        PEAAutoChargeDAO dao = (PEAAutoChargeDAO) Proxy.newProxyInstance(
                PEAAutoChargeDAO.class.getClassLoader(), new Class<?>[]{PEAAutoChargeDAO.class}, (proxy, method, args) -> null);
        PEAOtcDAO otcDao = (PEAOtcDAO) Proxy.newProxyInstance(
                PEAOtcDAO.class.getClassLoader(), new Class<?>[]{PEAOtcDAO.class}, (proxy, method, args) -> null);
        return new PEAAutoChargeServiceImpl(dao, otcDao);
    }

    @Test
    void 성공_200_본문없음은_빈_JSON에_statusCode만_담긴다() throws Exception {
        respStatus = 200;
        respBody = "";

        JSONObject res = service().deleteJson(baseUrl + "/v1/billing/BILLKEY", "test-secret");

        assertEquals("DELETE", receivedMethod.get());   // POST 가 아니라 DELETE
        assertEquals("Basic dGVzdC1zZWNyZXQ6", receivedAuth.get());   // base64("test-secret:")
        assertEquals("/v1/billing/BILLKEY", receivedPath.get());
        assertEquals(200, res.get("statusCode"));
        assertEquals(1, res.size());
    }

    @Test
    void 토스_에러객체_404는_code_message를_그대로_돌려준다() throws Exception {
        respStatus = 404;
        respBody = "{\"code\":\"NOT_FOUND\",\"message\":\"존재하지 않는 빌링키입니다.\"}";

        JSONObject res = service().deleteJson(baseUrl + "/v1/billing/BILLKEY", "test-secret");

        assertEquals(404, res.get("statusCode"));
        assertEquals("NOT_FOUND", res.get("code"));
        assertEquals("존재하지 않는 빌링키입니다.", res.get("message"));
    }

    @Test
    void 본문없는_404는_statusCode만_있고_code_message는_없다() throws Exception {
        respStatus = 404;
        respBody = "";

        JSONObject res = service().deleteJson(baseUrl + "/v1/billing/BILLKEY", "test-secret");

        assertEquals(404, res.get("statusCode"));
        assertFalse(res.containsKey("code"));
        assertFalse(res.containsKey("message"));
    }

    @Test
    void JSON이_아닌_404_본문은_예외없이_rawBody에_담긴다() throws Exception {
        respStatus = 404;
        respBody = "<html><body>404 Not Found</body></html>";

        JSONObject res = service().deleteJson(baseUrl + "/v1/billing/BILLKEY", "test-secret");

        assertEquals(404, res.get("statusCode"));
        assertTrue(((String) res.get("rawBody")).contains("404 Not Found"), res.toString());
    }
}
