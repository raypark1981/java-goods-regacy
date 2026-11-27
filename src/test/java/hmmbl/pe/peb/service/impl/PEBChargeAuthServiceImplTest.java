package hmmbl.pe.peb.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import hmmbl.pe.pea.service.PEAAutoChargeService;
import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.vo.PEAAutoChargeReq;
import hmmbl.pe.pea.vo.PEAAutoChargeResVO;
import hmmbl.pe.pea.vo.PEAAutoChargeVO;
import hmmbl.pe.peb.service.PEBChargeAuthPushSender;
import hmmbl.pe.peb.service.dao.PEBChargeAuthDAO;
import hmmbl.pe.peb.service.dao.PEBChargeLedgerDAO;
import hmmbl.pe.peb.vo.PEBChargeAuthReq;
import hmmbl.pe.peb.vo.PEBChargeAuthResVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PEBChargeAuthServiceImplTest {

    /** 시간을 마음대로 흘려보낼 수 있는 시계. 서비스와 저장소가 같은 시계를 본다. */
    private static class FakeClock {
        long now = 1_000_000L;

        void advanceSec(long sec) {
            now += sec * 1000L;
        }
    }

    /** Redis 서버 없이 쓰는 가짜 StringRedisTemplate. opsForValue 의 set/get 을 TTL 까지 흉내 낸다(시간은 FakeClock). */
    private static class FakeRedisTemplate extends StringRedisTemplate {
        private final FakeClock clock;
        private final Map<String, String> values = new HashMap<>();
        private final Map<String, Long> expiresAt = new HashMap<>();
        final List<String> setCalls = new ArrayList<>();

        FakeRedisTemplate(FakeClock clock) {
            this.clock = clock;
        }

        String value(String key) {
            Long expire = expiresAt.get(key);
            if (expire != null && clock.now >= expire) {
                values.remove(key);
                expiresAt.remove(key);
            }
            return values.get(key);
        }

        @Override
        public Boolean expire(String key, long timeout, TimeUnit unit) {
            if (value(key) == null) {
                return false;
            }
            expiresAt.put(key, clock.now + unit.toMillis(timeout));
            return true;
        }

        @Override
        public Boolean delete(String key) {
            expiresAt.remove(key);
            return values.remove(key) != null;
        }

        @Override
        @SuppressWarnings("unchecked")
        public ValueOperations<String, String> opsForValue() {
            return (ValueOperations<String, String>) Proxy.newProxyInstance(
                    ValueOperations.class.getClassLoader(), new Class<?>[]{ValueOperations.class},
                    (proxy, method, args) -> {
                        String key = (String) args[0];
                        switch (method.getName()) {
                            case "set":
                                values.put(key, (String) args[1]);
                                if (args.length == 2) {   // set(key, value) : 만료 없이 저장 (이후 expireAt 으로 만료를 건다)
                                    setCalls.add("set " + key);
                                    expiresAt.remove(key);
                                } else {                  // set(key, value, timeout, unit)
                                    setCalls.add("set " + key + " ttl=" + args[2] + " " + args[3]);
                                    expiresAt.put(key, clock.now + ((Long) args[2]) * 1000L);
                                }
                                return null;
                            case "setIfAbsent":
                                if (value(key) != null) {
                                    return false;
                                }
                                values.put(key, (String) args[1]);
                                if (args.length > 2) {   // setIfAbsent(key, value, timeout, unit)
                                    expiresAt.put(key, clock.now + ((Long) args[2]) * 1000L);
                                }   // setIfAbsent(key, value) 는 만료 없이 저장 (이후 expire 로 만료를 건다)
                                return true;
                            case "get":
                                return value(key);
                            default:
                                throw new UnsupportedOperationException(method.getName());
                        }
                    });
        }
    }

    private static class StubDao implements PEBChargeAuthDAO {
        String dbNow = "20261103100000";
        /** 조회할 때마다 돌려줄 간편인증 이력 (실제로는 SQL 이 시간/고객으로 걸러 주는 부분을 테스트에서는 직접 정함) */
        List<Map<String, Object>> rows = new ArrayList<>();
        // 마지막 조회 인자 기록
        String lastMcustNo;
        String lastStartDtm;
        int lastValidSec;
        String lastPurpse;
        String lastType;

        @Override
        public String selectDbNow() {
            return dbNow;
        }

        @Override
        public List<Map<String, Object>> selectSimpCertList(String mcustNo, String startDtm, int validSec, String certPurpseGbcd, String certTypeGbcd) {
            lastMcustNo = mcustNo;
            lastStartDtm = startDtm;
            lastValidSec = validSec;
            lastPurpse = certPurpseGbcd;
            lastType = certTypeGbcd;
            return rows;
        }

        void addRow(long seq) {
            Map<String, Object> row = new HashMap<>();
            row.put("SIMP_CERT_REQN_SEQ", new BigDecimal(seq));   // Oracle NUMBER 는 BigDecimal 로 온다
            row.put("MCUST_NO", "TEST0001");
            rows.add(row);
        }
    }

    /** 원장 DAO 가짜. 저장한 내용을 메모리에 들고 있다가 그대로 조회해 준다. */
    private static class StubLedgerDao implements PEBChargeLedgerDAO {
        final Map<String, Map<String, Object>> ledgers = new HashMap<>();
        final Map<String, Map<String, Object>> ptcs = new HashMap<>();
        final List<String> ledgerMcustNos = new ArrayList<>();
        boolean failOnInsert;

        @Override
        public Map<String, Object> selectChargeLedger(String mcustNo, String aprvlLedgNo) {
            Map<String, Object> ledger = ledgers.get(aprvlLedgNo);
            return ledger != null && mcustNo.equals(ledger.get("MCUST_NO")) ? ledger : null;
        }

        @Override
        public Map<String, Object> selectLatestLedgerPtc(String aprvlLedgNo) {
            return ptcs.get(aprvlLedgNo);
        }

        @Override
        public int insertDummyLedger(String aprvlLedgNo, String mcustNo, long befRmndPnt, String regDtm) {
            if (failOnInsert) {
                throw new IllegalStateException("insert 실패");
            }
            Map<String, Object> row = new HashMap<>();
            row.put("MCUST_NO", mcustNo);
            row.put("BEF_RMND_PNT", new BigDecimal(befRmndPnt));
            ledgers.put(aprvlLedgNo, row);
            ledgerMcustNos.add(mcustNo);
            return 1;
        }

        @Override
        public int insertDummyLedgerPtc(String apledgPtcno, String aprvlLedgNo, long ocrnPnt, String regDtm) {
            Map<String, Object> row = new HashMap<>();
            row.put("OCRN_PNT", new BigDecimal(ocrnPnt));
            ptcs.put(aprvlLedgNo, row);
            return 1;
        }
    }

    private static class RecordingPushSender implements PEBChargeAuthPushSender {
        final List<String> sent = new ArrayList<>();
        boolean shouldFail;

        @Override
        public void send(String mcustNo, String authId, String pushMessage, String deepLink) throws Exception {
            if (shouldFail) {
                throw new IllegalStateException("push server down");
            }
            sent.add(mcustNo + "|" + authId + "|" + deepLink + "|" + pushMessage);
        }
    }

    /** 충전계좌 조회(selectChrgAcntList)만 가짜로 응답하는 DAO. 조회한 조건을 기록한다. */
    private static class AccountDaoStub {
        List<PEAAutoChargeVO> accounts = new ArrayList<>();
        PEAAutoChargeVO lastFilter;
        final PEAAutoChargeDAO dao = (PEAAutoChargeDAO) Proxy.newProxyInstance(
                PEAAutoChargeDAO.class.getClassLoader(), new Class<?>[]{PEAAutoChargeDAO.class},
                (proxy, method, args) -> {
                    if ("selectChrgAcntList".equals(method.getName())) {
                        lastFilter = (PEAAutoChargeVO) args[0];
                        return accounts;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });

        void setAccount(String bankAcntNm, String acntNo) {
            PEAAutoChargeVO account = new PEAAutoChargeVO();
            account.setBankAcntNm(bankAcntNm);
            account.setAcntNo(acntNo);
            accounts = new ArrayList<>(List.of(account));
        }
    }

    private FakeClock clock;
    private AccountDaoStub accountDao;
    private StubDao dao;
    private StubLedgerDao ledgerDao;
    private RecordingPushSender pushSender;
    private FakeRedisTemplate redis;
    private PEBChargeAuthServiceImpl service;

    // 토스 자동충전 결제(requestAutoCharge)만 가로채는 가짜 서비스. 실제 토스/나이스 호출 없이 "무엇을 넘겼는지"만 기록한다.
    private final List<PEAAutoChargeReq.Charge> paidCharges = new ArrayList<>();
    private boolean failPayment;
    private final PEAAutoChargeService autoChargeService = (PEAAutoChargeService) Proxy.newProxyInstance(
            PEAAutoChargeService.class.getClassLoader(), new Class<?>[] {PEAAutoChargeService.class},
            (proxy, method, args) -> {
                if (!"requestAutoCharge".equals(method.getName())) {
                    throw new UnsupportedOperationException(method.getName());
                }
                if (failPayment) {
                    throw new IllegalStateException("토스 결제 실패");
                }
                paidCharges.add((PEAAutoChargeReq.Charge) args[0]);
                PEAAutoChargeResVO res = new PEAAutoChargeResVO();
                res.setMcustNo(((PEAAutoChargeReq.Charge) args[0]).getMcustNo());
                res.setPaymentKey("PAYKEY" + paidCharges.size());
                res.setOrderId("ORDER" + paidCharges.size());
                res.setStatus("SUCCESS");
                return res;
            });

    @BeforeEach
    void setUp() {
        clock = new FakeClock();
        dao = new StubDao();
        accountDao = new AccountDaoStub();
        ledgerDao = new StubLedgerDao();
        accountDao.setAccount("우리은행", "1002123457392");
        pushSender = new RecordingPushSender();
        redis = new FakeRedisTemplate(clock);
        service = new PEBChargeAuthServiceImpl(redis, pushSender, dao, accountDao.dao, ledgerDao, autoChargeService) {
            @Override
            protected long nowMillis() {
                return clock.now;
            }
        };
    }

    private PEBChargeAuthReq.AuthPush pushReq() {
        PEBChargeAuthReq.AuthPush reqVO = new PEBChargeAuthReq.AuthPush();
        reqVO.setMcustNo("TEST0001");
        reqVO.setChrgAmt(100000);
        reqVO.setAcntSeq(1);
        return reqVO;
    }

    @Test
    void 푸시요청하면_PENDING_3분_푸시발송_DB시각이_Redis에_저장된다() throws Exception {
        PEBChargeAuthResVO.Push res = service.requestAuthPush(pushReq());

        assertNotNull(res.getAuthId());
        assertEquals("PENDING", res.getStatus());
        assertEquals(180, res.getRemainSec());
        assertEquals("Y", res.getPushYn());
        assertTrue(res.getPushMessage().contains("우리 ****7392 계좌에서 100,000원을 충전합니다."), res.getPushMessage());

        // 계좌 정보는 요청값이 아니라 이 고객의 충전계좌에서 조회한다
        assertEquals("TEST0001", accountDao.lastFilter.getMcustNo());
        assertEquals(1, accountDao.lastFilter.getAcntSeq());

        assertEquals(1, pushSender.sent.size());
        // 푸시 딥링크는 authId 기반이고, QR 값은 따로 만든다
        assertTrue(pushSender.sent.get(0).contains("hpoint://charge-auth?authId=" + res.getAuthId()), pushSender.sent.get(0));

        // 인증 시작 기준은 WAS 가 아니라 DB 시각이어야 한다
        assertTrue(redis.value(res.getAuthId() + ":event:authpush").contains("\"dbStartDtm\":\"20261103100000\""));
    }

    @Test
    void QR값은_chrgAuthPtnr_주소에_인코딩한_문구와_만료시각_yyyyMMddHHmmss를_담는다() throws Exception {
        String qrValue = service.requestAuthPush(pushReq()).getQrValue();

        String prefix = "hpoint://chrgAuthPtnr?msg=";
        assertTrue(qrValue.startsWith(prefix), qrValue);

        int endDtmAt = qrValue.indexOf("&vlidEndDtm=");
        String msg = java.net.URLDecoder.decode(qrValue.substring(prefix.length(), endDtmAt), "UTF-8");

        // 계좌는 우리은행 1002123457392 → 끝 3자리 392. 날짜는 오늘이라 앞부분만 확인한다
        assertTrue(msg.matches("\\d{4}\\.\\d{2}\\.\\d{2} 등록하신\\n우리은행\\(392\\) 계좌에서 100,000원을 충전합니다\\."), msg);
        assertFalse(qrValue.contains(" "), qrValue);
        assertFalse(qrValue.contains("+"), qrValue);
        // 인증 시작 DB 시각 20261103100000 + 유효시간 180초
        assertTrue(qrValue.endsWith("&vlidEndDtm=20261103100300"), qrValue);
    }

    @Test
    void QR값은_은행명이_없거나_계좌가_짧아도_만들어진다() throws Exception {
        accountDao.setAccount(null, "12");

        String qrValue = service.requestAuthPush(pushReq()).getQrValue();
        String msg = java.net.URLDecoder.decode(qrValue.substring(qrValue.indexOf("msg=") + 4, qrValue.indexOf("&vlidEndDtm=")), "UTF-8");

        assertTrue(msg.contains("\n 계좌에서 100,000원을 충전합니다."), msg);
    }

    @Test
    void 상태조회는_인증대기일때만_푸시때_만든_QR값을_내려주고_승인_만료에는_뺀다() throws Exception {
        PEBChargeAuthResVO.Push push = service.requestAuthPush(pushReq());

        assertEquals(push.getQrValue(), service.getAuthStatus(push.getAuthId()).getQrValue());

        // 응답 JSON 에도 실려야 한다
        assertTrue(new ObjectMapper().writeValueAsString(service.getAuthStatus(push.getAuthId())).contains("hpoint://chrgAuthPtnr"));

        // 승인되면 QR 이 필요 없어서 빠진다
        service.approveAuthForTest(push.getAuthId());
        assertNull(service.getAuthStatus(push.getAuthId()).getQrValue());

        // 만료돼도 빠진다
        String expiredAuthId = service.requestAuthPush(pushReq()).getAuthId();
        clock.advanceSec(PEBChargeAuthServiceImpl.VALID_SEC);
        assertNull(service.getAuthStatus(expiredAuthId).getQrValue());
    }

    @Test
    void 인증요청은_UUID키로_저장하고_값과_만료를_상대_TTL로_한번에_넣는다() throws Exception {
        String authId = service.requestAuthPush(pushReq()).getAuthId();

        // 인증 요청번호 = UUID (암호화/해시 없음)
        assertTrue(authId.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"), authId);

        // 값과 만료를 한 번에, 절대 시각(expireAt)이 아니라 "N초 뒤"로 (유효시간 180초 + 여유 60초 = 240초)
        String key = authId + ":event:authpush";
        assertEquals(List.of("set " + key + " ttl=240 SECONDS"), redis.setCalls);
    }

    @Test
    void 푸시발송이_실패해도_요청은_성공하고_pushYn_N이다() throws Exception {
        pushSender.shouldFail = true;

        PEBChargeAuthResVO.Push res = service.requestAuthPush(pushReq());

        assertEquals("N", res.getPushYn());
        assertEquals("PENDING", service.getAuthStatus(res.getAuthId()).getStatus());
    }

    @Test
    void 이력이_없으면_PENDING_이력이_생기면_APPROVED이고_조회조건은_고객_시각_목적_유형이다() throws Exception {
        String authId = service.requestAuthPush(pushReq()).getAuthId();

        clock.advanceSec(30);
        PEBChargeAuthResVO.Status waiting = service.getAuthStatus(authId);
        assertEquals("PENDING", waiting.getStatus());
        assertEquals(150, waiting.getRemainSec());
        assertEquals("TEST0001", dao.lastMcustNo);
        assertEquals("20261103100000", dao.lastStartDtm);
        assertEquals(180, dao.lastValidSec);
        assertEquals("32", dao.lastPurpse);
        assertEquals("04", dao.lastType);

        dao.addRow(23409L);
        clock.advanceSec(2);
        PEBChargeAuthResVO.Status done = service.getAuthStatus(authId);
        assertEquals("APPROVED", done.getStatus());
        assertEquals(0, done.getRemainSec());

        // 완료 후에도 같은 답 (이력 조회가 사라져도)
        dao.rows.clear();
        clock.advanceSec(60);
        assertEquals("APPROVED", service.getAuthStatus(authId).getStatus());
    }

    @Test
    void 같은_고객이_동시에_건_요청은_인증이력_한건으로_모두_완료된다() throws Exception {
        // 인증 row 에는 어느 요청의 인증인지가 없어서 중복 사용을 막지 않는다 (알고 감수하는 동작)
        String authA = service.requestAuthPush(pushReq()).getAuthId();
        String authB = service.requestAuthPush(pushReq()).getAuthId();
        dao.addRow(100L);

        assertEquals("APPROVED", service.getAuthStatus(authA).getStatus());
        assertEquals("APPROVED", service.getAuthStatus(authB).getStatus());
    }

    @Test
    void 유효시간이_지나면_EXPIRED() throws Exception {
        String authId = service.requestAuthPush(pushReq()).getAuthId();

        clock.advanceSec(PEBChargeAuthServiceImpl.VALID_SEC);
        PEBChargeAuthResVO.Status status = service.getAuthStatus(authId);

        assertEquals("EXPIRED", status.getStatus());
        assertEquals(0, status.getRemainSec());
    }

    @Test
    void 만료후_여유시간이_지나면_저장소에서_사라져_존재하지_않는_요청이다() throws Exception {
        String authId = service.requestAuthPush(pushReq()).getAuthId();

        clock.advanceSec(PEBChargeAuthServiceImpl.VALID_SEC + PEBChargeAuthServiceImpl.KEEP_AFTER_EXPIRE_SEC - 1);
        assertEquals("EXPIRED", service.getAuthStatus(authId).getStatus());

        clock.advanceSec(2);
        assertThrows(IllegalStateException.class, () -> service.getAuthStatus(authId));
    }

    @Test
    void 테스트승인은_이력_없이_APPROVED가_되고_만료된_요청은_승인할_수_없다() throws Exception {
        String authId = service.requestAuthPush(pushReq()).getAuthId();

        assertEquals("APPROVED", service.approveAuthForTest(authId).getStatus());
        assertEquals("APPROVED", service.getAuthStatus(authId).getStatus());

        String expired = service.requestAuthPush(pushReq()).getAuthId();
        clock.advanceSec(PEBChargeAuthServiceImpl.VALID_SEC);
        assertThrows(IllegalStateException.class, () -> service.approveAuthForTest(expired));
    }

    @Test
    void 필수값이_없거나_잘못되면_예외() {
        PEBChargeAuthReq.AuthPush noCust = pushReq();
        noCust.setMcustNo("");
        assertThrows(IllegalArgumentException.class, () -> service.requestAuthPush(noCust));

        PEBChargeAuthReq.AuthPush zeroAmt = pushReq();
        zeroAmt.setChrgAmt(0);
        assertThrows(IllegalArgumentException.class, () -> service.requestAuthPush(zeroAmt));

        assertThrows(IllegalStateException.class, () -> service.getAuthStatus("없는-번호"));
        assertThrows(IllegalArgumentException.class, () -> service.getAuthStatus(""));
    }

    @Test
    void 푸시문구는_조회한_계좌의_은행명_뒤_은행을_떼고_끝4자리를_쓴다() throws Exception {
        accountDao.setAccount("KB국민은행", "123456783998");

        assertTrue(service.requestAuthPush(pushReq()).getPushMessage().contains("KB국민 ****3998 계좌에서"));
    }

    @Test
    void 은행명이_없는_계좌는_은행명을_생략한다() throws Exception {
        accountDao.setAccount(null, "1002123457392");

        assertTrue(service.requestAuthPush(pushReq()).getPushMessage().contains("등록하신 ****7392 계좌에서"));
    }

    @Test
    void 계좌순번이_없거나_이_고객의_계좌가_아니면_예외이고_푸시는_나가지_않는다() {
        PEBChargeAuthReq.AuthPush noSeq = pushReq();
        noSeq.setAcntSeq(null);
        assertThrows(IllegalArgumentException.class, () -> service.requestAuthPush(noSeq));

        accountDao.accounts = new ArrayList<>();   // 조회 결과 없음 (남의 계좌 / 삭제된 계좌 / 없는 계좌)
        assertThrows(IllegalStateException.class, () -> service.requestAuthPush(pushReq()));

        assertEquals(0, pushSender.sent.size());
    }

    @Test
    void 남은시간_0도_JSON에서_빠지지_않는다() throws Exception {
        // BaseVo 가 NON_EMPTY 라서, 만료/승인 시 remainSec=0 이 응답에서 사라지면 화면이 NaN 처리를 해야 한다.
        String authId = service.requestAuthPush(pushReq()).getAuthId();
        clock.advanceSec(PEBChargeAuthServiceImpl.VALID_SEC);

        String json = new ObjectMapper().writeValueAsString(service.getAuthStatus(authId));

        assertTrue(json.contains("\"remainSec\":0"), json);
        assertTrue(json.contains("\"status\":\"EXPIRED\""), json);
    }

    // ── 충전 실행 / 충전 결과 ──

    private String approvedAuthId() throws Exception {
        String authId = service.requestAuthPush(pushReq()).getAuthId();
        service.approveAuthForTest(authId);
        return authId;
    }

    @Test
    void 인증이_끝나지_않은_요청은_충전할_수_없다() throws Exception {
        String authId = service.requestAuthPush(pushReq()).getAuthId();

        assertThrows(IllegalStateException.class, () -> service.executeCharge(authId));
        assertTrue(ledgerDao.ledgers.isEmpty());
    }

    @Test
    void 인증이_끝나면_충전하고_승인원장번호를_돌려주며_결과는_충전전_충전후를_담는다() throws Exception {
        String authId = approvedAuthId();

        String aprvlLedgNo = service.executeCharge(authId).getAprvlLedgNo();
        PEBChargeAuthResVO.ChargeResult result = service.getChargeResult("TEST0001", aprvlLedgNo);

        assertEquals(1, ledgerDao.ledgers.size());
        assertEquals(100000L, result.getChargeAmount());
        assertEquals(PEBChargeAuthServiceImpl.DUMMY_BEFORE_PNT, result.getBeforePnt());
        assertEquals(PEBChargeAuthServiceImpl.DUMMY_BEFORE_PNT + 100000L, result.getAfterPnt());
        assertEquals(aprvlLedgNo, result.getAprvlLedgNo());
    }

    @Test
    void 같은_인증으로_여러번_불러도_충전은_한번만_되고_같은_번호를_돌려준다() throws Exception {
        String authId = approvedAuthId();

        String first = service.executeCharge(authId).getAprvlLedgNo();
        String second = service.executeCharge(authId).getAprvlLedgNo();

        assertEquals(first, second);
        assertEquals(1, ledgerDao.ledgerMcustNos.size());
    }

    @Test
    void 충전이_실패하면_잠금을_풀어서_다시_시도할_수_있다() throws Exception {
        String authId = approvedAuthId();
        ledgerDao.failOnInsert = true;
        assertThrows(IllegalStateException.class, () -> service.executeCharge(authId));

        ledgerDao.failOnInsert = false;
        String aprvlLedgNo = service.executeCharge(authId).getAprvlLedgNo();

        assertNotNull(aprvlLedgNo);
        assertEquals(1, ledgerDao.ledgers.size());
    }

    @Test
    void 충전결과는_다른_고객의_번호나_없는_번호면_예외이고_필수값이_없어도_예외() throws Exception {
        String aprvlLedgNo = service.executeCharge(approvedAuthId()).getAprvlLedgNo();

        assertThrows(IllegalStateException.class, () -> service.getChargeResult("OTHER001", aprvlLedgNo));
        assertThrows(IllegalStateException.class, () -> service.getChargeResult("TEST0001", "999"));
        assertThrows(IllegalArgumentException.class, () -> service.getChargeResult("TEST0001", ""));
        assertThrows(IllegalArgumentException.class, () -> service.getChargeResult(null, aprvlLedgNo));
    }

    // ===== executeAutoCharge: Redis 의 금액/계좌순번으로 토스 자동충전 결제 =====

    @Test
    void 인증이_끝나면_Redis에_저장된_금액과_계좌순번으로_결제한다() throws Exception {
        String authId = approvedAuthId();   // pushReq: 100,000원, acntSeq 1

        PEAAutoChargeResVO res = service.executeAutoCharge("TEST0001", authId);

        assertEquals(1, paidCharges.size());
        assertEquals("TEST0001", paidCharges.get(0).getMcustNo());
        assertEquals(100000, paidCharges.get(0).getChargeAmt());
        assertEquals(1, paidCharges.get(0).getAcntSeq());
        assertEquals("PAYKEY1", res.getPaymentKey());
    }

    @Test
    void 인증이_끝나지_않았거나_남의_요청이면_결제하지_않는다() throws Exception {
        String pendingId = service.requestAuthPush(pushReq()).getAuthId();
        assertThrows(IllegalStateException.class, () -> service.executeAutoCharge("TEST0001", pendingId));

        String approvedId = approvedAuthId();
        assertThrows(IllegalStateException.class, () -> service.executeAutoCharge("OTHER001", approvedId));
        assertThrows(IllegalStateException.class, () -> service.executeAutoCharge(null, approvedId));

        assertEquals(0, paidCharges.size());
    }

    @Test
    void 같은_인증으로_여러번_불러도_결제는_한번만_되고_같은_결과를_돌려준다() throws Exception {
        String authId = approvedAuthId();

        PEAAutoChargeResVO first = service.executeAutoCharge("TEST0001", authId);
        PEAAutoChargeResVO second = service.executeAutoCharge("TEST0001", authId);

        assertEquals(1, paidCharges.size());
        assertEquals(first.getPaymentKey(), second.getPaymentKey());
        assertEquals(first.getOrderId(), second.getOrderId());
    }

    @Test
    void 결제가_실패하면_잠금을_풀어서_다시_시도할_수_있다() throws Exception {
        String authId = approvedAuthId();
        failPayment = true;
        assertThrows(IllegalStateException.class, () -> service.executeAutoCharge("TEST0001", authId));

        failPayment = false;
        PEAAutoChargeResVO res = service.executeAutoCharge("TEST0001", authId);

        assertEquals("PAYKEY1", res.getPaymentKey());
        assertEquals(1, paidCharges.size());
    }

    // ===== resendAuthPush: [인증 다시 보내기]는 이전 authId 만 받고 Redis 의 금액/계좌순번을 쓴다 =====

    @Test
    void 다시_보내면_Redis의_금액과_계좌순번으로_새_인증을_만들고_이전_요청은_지운다() throws Exception {
        String oldAuthId = service.requestAuthPush(pushReq()).getAuthId();   // 100,000원, acntSeq 1
        accountDao.lastFilter = null;

        PEBChargeAuthResVO.Push res = service.resendAuthPush("TEST0001", oldAuthId);

        assertNotNull(res.getAuthId());
        assertFalse(oldAuthId.equals(res.getAuthId()));
        assertEquals("PENDING", res.getStatus());
        assertEquals(180, res.getRemainSec());
        assertEquals(2, pushSender.sent.size());                        // 푸시가 다시 나갔다
        assertEquals(1, accountDao.lastFilter.getAcntSeq());            // 저장돼 있던 계좌순번으로 조회
        assertTrue(res.getPushMessage().contains("100,000원"), res.getPushMessage());   // 저장돼 있던 금액
        assertThrows(IllegalStateException.class, () -> service.getAuthStatus(oldAuthId));   // 이전 요청은 지워졌다
    }

    @Test
    void 이전_요청이_이미_지워졌으면_새로_만들지_않고_EXPIRED만_돌려준다() throws Exception {
        String oldAuthId = service.requestAuthPush(pushReq()).getAuthId();
        clock.advanceSec(180 + 60 + 1);   // 유효시간 + 여유시간이 지나 Redis 에서 지워진다

        PEBChargeAuthResVO.Push res = service.resendAuthPush("TEST0001", oldAuthId);

        assertEquals("EXPIRED", res.getStatus());
        assertNull(res.getAuthId());
        assertEquals(1, pushSender.sent.size());   // 푸시를 또 보내지 않는다
    }

    @Test
    void 남의_요청이거나_인증이_끝난_요청은_다시_보낼_수_없다() throws Exception {
        String authId = service.requestAuthPush(pushReq()).getAuthId();
        assertThrows(IllegalStateException.class, () -> service.resendAuthPush("OTHER001", authId));

        service.approveAuthForTest(authId);
        assertThrows(IllegalStateException.class, () -> service.resendAuthPush("TEST0001", authId));

        assertThrows(IllegalArgumentException.class, () -> service.resendAuthPush("TEST0001", " "));
        assertThrows(IllegalArgumentException.class, () -> service.resendAuthPush(null, authId));
        assertEquals(1, pushSender.sent.size());
    }
}
