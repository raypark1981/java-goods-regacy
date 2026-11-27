package hmmbl.pe.peb.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import hmmbl.pe.pea.service.PEAAutoChargeService;
import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.vo.PEAAutoChargeReq;
import hmmbl.pe.pea.vo.PEAAutoChargeResVO;
import hmmbl.pe.pea.vo.PEAAutoChargeVO;
import hmmbl.pe.peb.service.PEBChargeAuthPushSender;
import hmmbl.pe.peb.service.PEBChargeAuthService;
import hmmbl.pe.peb.service.dao.PEBChargeAuthDAO;
import hmmbl.pe.peb.service.dao.PEBChargeLedgerDAO;
import hmmbl.pe.peb.vo.PEBChargeAuthReq;
import hmmbl.pe.peb.vo.PEBChargeAuthResVO;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * 충전 인증(앱 푸시 / QR) 서비스 구현.
 *
 * <p><b>동작 방식</b>
 * <ol>
 *   <li>[충전하기] → {@link #requestAuthPush}: DB 시각을 "인증 시작 시각"으로 잡아 인증 요청을 Redis({@link StringRedisTemplate})에
 *       저장하고, 앱 푸시를 보낸다({@link PEBChargeAuthPushSender}).</li>
 *   <li>화면 폴링 → {@link #getAuthStatus}: 인증 시작 시각부터 유효시간(3분) 안에 이 고객의 간편인증 이력(CU_SIMP_CERT_HIS)이
 *       한 건이라도 쌓였으면 인증 완료로 본다. (그 테이블은 성공 여부와 상관없이 row가 들어가지만, 여기서는 row 존재 = 성공으로 취급)</li>
 * </ol>
 *
 * <p><b>안전장치</b>
 * <ul>
 *   <li>조회는 반드시 이 요청의 고객번호로 한정한다. (다른 고객의 인증 row가 내 인증 완료로 잡히지 않게)</li>
 *   <li>기준 시각은 WAS 가 아니라 DB 시각이다. REG_DTM 도 DB 가 찍은 값이라 같은 시계끼리 비교된다.</li>
 *   <li>인증 요청은 Redis TTL 로 알아서 지워진다. (유효시간 + 여유 60초)</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class PEBChargeAuthServiceImpl implements PEBChargeAuthService {

    private static final Logger logger = LoggerFactory.getLogger(PEBChargeAuthServiceImpl.class);

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_EXPIRED = "EXPIRED";

    // 인증 유효시간(초). 화면 타이머와 간편인증 이력 조회 구간이 같은 값을 쓴다. (요청으로 바꿀 수 없고 서버에서만 정한다)
    static final int VALID_SEC = 180;

    // 유효시간이 지난 뒤에도 인증 요청을 잠깐 남겨 둬서, 늦게 도착한 폴링에 "만료"라고 답할 수 있게 한다.
    static final int KEEP_AFTER_EXPIRE_SEC = 60;
    // 인증이 완료된 뒤 상태를 남겨 두는 시간 (완료 후 폴링/재확인이 같은 답을 받도록)
    static final int KEEP_AFTER_APPROVED_SEC = 300;

    // 임시 확인 TODO 간편인증 이력(CU_SIMP_CERT_HIS) 조회 조건. 사진 속 예시 값을 그대로 썼다. 충전하기 전용 코드가 따로 있으면 교체.
    static final String CERT_PURPSE_GBCD = "32";   // 자동충전_본인인증
    static final String CERT_TYPE_GBCD = "04";     // 간편인증

    // 임시 확인 TODO 앱이 인증 화면을 여는 실제 딥링크 형식으로 교체
    private static final String DEEP_LINK_PREFIX = "hpoint://charge-auth?authId=";

    // [로컬 더미 충전] 충전 직전 포인트로 쓰는 고정값. 회사에서는 실제 충전 처리가 원장에 쌓은 값이 나온다.
    static final long DUMMY_BEFORE_PNT = 2000L;

    // 토스 결제 주문명. /autoCharge.nhd 는 화면이 보내지만 여기서는 Redis 값만 쓰므로 서버가 정한다.
    private static final String AUTO_CHARGE_ORDER_NAME = "H.Point 포인트 충전";

    // QR(바코드)로 만들 값의 주소: hpoint://chrgAuthPtnr?msg={앱에 보여줄 문구}&vlidEndDtm={인증 만료 시각}
    private static final String QR_VALUE_PREFIX = "hpoint://chrgAuthPtnr";
    // 만료 시각(vlidEndDtm) 형식. OTC 발급(PEAOtcServiceImpl)이 쓰는 형식과 같다.
    private static final DateTimeFormatter DTM_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private static final DateTimeFormatter PUSH_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy.MM.dd");

    // Redis 에 JSON 으로 저장되는 인증 요청(Map)의 키: mcustNo, chrgAmt, acntSeq, dbStartDtm(인증 시작 DB 시각, yyyyMMddHHmmss),
    // createdAtMillis(인증 시작 WAS 시각 - 남은 시간/만료 계산용), qrValue(QR 으로 만들 값), status, approvedCertSeq, testApproved([테스트용] 앱 인증 없이 승인), aprvlLedgNo(충전이 끝난 뒤 승인원장번호),
    // paymentKey/orderId/payStatus/payMessage(executeAutoCharge 결제가 끝난 뒤 결과)

    // 인증 요청/쓴 인증 row 표시를 잠깐 저장하는 Redis
    private final StringRedisTemplate redisTemplate;
    private final PEBChargeAuthPushSender pushSender;
    private final PEBChargeAuthDAO dao;
    // 연동계좌(은행명/계좌번호) 조회용. 푸시 문구에 쓸 계좌 정보를 요청값이 아니라 DB 에서 가져온다.
    private final PEAAutoChargeDAO peaAutoChargeDAO;
    // 충전 원장(충전 전/후 포인트) 조회, 로컬 더미 충전의 원장 저장용
    private final PEBChargeLedgerDAO ledgerDao;
    // 토스 자동충전 결제(빌링키 결제 → 나이스 충전). executeAutoCharge 가 Redis 값으로 이 서비스의 requestAutoCharge 를 부른다.
    private final PEAAutoChargeService peaAutoChargeService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 현재 시각(밀리초). 테스트에서 시간을 흘려보내려고 오버라이드할 수 있게 분리했다. */
    protected long nowMillis() {
        return System.currentTimeMillis();
    }

    @Override
    public PEBChargeAuthResVO.Push requestAuthPush(PEBChargeAuthReq.AuthPush reqVO) throws Exception {
        if (reqVO == null || reqVO.getMcustNo() == null || reqVO.getMcustNo().isEmpty()) {
            throw new IllegalArgumentException("고객번호는 필수입니다.");
        }
        if (reqVO.getChrgAmt() == null || reqVO.getChrgAmt() <= 0) {
            throw new IllegalArgumentException("충전 금액은 0보다 커야 합니다.");
        }

        if (reqVO.getAcntSeq() == null) {
            throw new IllegalArgumentException("연동계좌 순번은 필수입니다.");
        }

        // 계좌 정보는 화면이 보낸 값이 아니라 이 고객의 충전계좌에서 찾는다. (남의 계좌/없는 계좌로 요청하면 여기서 막힌다)
        PEAAutoChargeVO chargeAccount = findChargeAccount(reqVO.getMcustNo(), reqVO.getAcntSeq());

        long now = nowMillis();
        String dbStartDtm = dao.selectDbNow();

        // QR 값은 인증 요청번호(authId)와 상관없이 만들 수 있어서 먼저 만들어 Redis 에 같이 저장한다.
        // 화면은 이 값을 푸시 응답이 아니라 상태 조회(chargeAuthStatus) 응답으로 받는다. (새로고침해도, 다시 보내기로 authId 가 바뀌어도 같은 방식)
        String qrValue = buildQrValue(chargeAccount, reqVO.getChrgAmt(), now, dbStartDtm);

        Map<String, Object> map = new HashMap<>();
        map.put("mcustNo", reqVO.getMcustNo());
        map.put("chrgAmt", reqVO.getChrgAmt());
        map.put("acntSeq", reqVO.getAcntSeq());
        map.put("dbStartDtm", dbStartDtm);
        map.put("qrValue", qrValue);
        map.put("createdAtMillis", now);
        map.put("status", STATUS_PENDING);

        // Redis 에 저장하고 인증 요청번호를 받는다. (요청번호는 redisInsertAuth 가 만든다)
        String authId = redisInsertAuth(map);

        String pushMessage = buildPushMessage(chargeAccount, reqVO.getChrgAmt(), now);
        String deepLink = DEEP_LINK_PREFIX + authId;

        // 푸시가 실패해도 QR 로 인증할 수 있으니 요청 자체는 실패시키지 않고, 결과만 알려준다.
        String pushYn = "Y";
        try {
            pushSender.send(reqVO.getMcustNo(), authId, pushMessage, deepLink);
        } catch (Exception e) {
            pushYn = "N";
            logger.warn("충전 인증 앱 푸시 발송 실패 - mcustNo: {}, authId: {}", reqVO.getMcustNo(), authId, e);
        }

        PEBChargeAuthResVO.Push resVO = new PEBChargeAuthResVO.Push();
        resVO.setAuthId(authId);
        resVO.setStatus(STATUS_PENDING);
        resVO.setRemainSec(VALID_SEC);
        resVO.setPushYn(pushYn);
        resVO.setPushMessage(pushMessage);
        resVO.setQrValue(qrValue);
        return resVO;
    }

    @Override
    public PEBChargeAuthResVO.Push resendAuthPush(String mcustNo, String authId) throws Exception {
        if (isBlank(mcustNo) || isBlank(authId)) {
            throw new IllegalArgumentException("고객번호와 인증 요청번호는 필수입니다.");
        }

        // 이전 요청이 Redis 에 없으면(만료 후 여유 시간도 지남) 금액/계좌를 알 수 없다. 오류가 아니라 EXPIRED 로 알려서 화면이 처음부터 다시 시작하게 한다.
        String json = redisTemplate.opsForValue().get(String.format("%s:event:authpush", authId));
        if (json == null) {
            logger.info("충전 인증 다시 보내기 - 이전 요청이 이미 지워짐. mcustNo: {}, authId: {}", mcustNo, authId);
            PEBChargeAuthResVO.Push expired = new PEBChargeAuthResVO.Push();
            expired.setStatus(STATUS_EXPIRED);
            return expired;
        }
        Map<String, Object> map = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() { });

        // 로그인한 본인의 요청만 다시 보낼 수 있다.
        if (!mcustNo.equals(map.get("mcustNo"))) {
            throw new IllegalStateException("본인의 충전 요청이 아닙니다.");
        }
        // 인증이 끝났거나 결제까지 끝난 요청은 다시 보낼 이유가 없다. (인증을 또 받게 하거나 같은 금액을 한 번 더 결제하게 만들지 않는다)
        if (STATUS_APPROVED.equals(map.get("status")) || map.get("paymentKey") != null || map.get("aprvlLedgNo") != null) {
            throw new IllegalStateException("이미 인증이 완료된 요청은 다시 보낼 수 없습니다.");
        }

        // 금액과 계좌순번은 요청이 아니라 처음 인증 요청 때 Redis 에 저장해 둔 값을 쓴다.
        PEBChargeAuthReq.AuthPush reqVO = new PEBChargeAuthReq.AuthPush();
        reqVO.setMcustNo(mcustNo);
        reqVO.setChrgAmt((int) longOf(map, "chrgAmt"));
        reqVO.setAcntSeq((int) longOf(map, "acntSeq"));
        PEBChargeAuthResVO.Push resVO = requestAuthPush(reqVO);

        // 새 요청이 만들어진 뒤에 이전 요청을 지운다. (새 요청 만들기가 실패하면 이전 요청은 그대로 남는다)
        redisTemplate.delete(String.format("%s:event:authpush", authId));
        logger.info("충전 인증 다시 보내기 - mcustNo: {}, 이전 authId: {}, 새 authId: {}", mcustNo, authId, resVO.getAuthId());
        return resVO;
    }

    @Override
    public PEBChargeAuthResVO.Status getAuthStatus(String authId) throws Exception {
        Map<String, Object> map = getAuthMap(authId);

        if (!STATUS_APPROVED.equals(map.get("status")) && isAuthCompleted(authId, map)) {
            map.put("status", STATUS_APPROVED);
            redisUpdateAuth(authId, map, KEEP_AFTER_APPROVED_SEC);
            logger.info("충전 인증 완료 - mcustNo: {}, authId: {}, simpCertReqnSeq: {}", map.get("mcustNo"), authId, map.get("approvedCertSeq"));
        }

        return toStatus(authId, map, nowMillis());
    }

    @Override
    public PEBChargeAuthResVO.Status approveAuthForTest(String authId) throws Exception {
        Map<String, Object> map = getAuthMap(authId);
        long now = nowMillis();

        if (!STATUS_APPROVED.equals(map.get("status"))) {
            if (isExpired(map, now)) {
                throw new IllegalStateException("인증 시간이 지난 요청은 승인할 수 없습니다.");
            }
            map.put("testApproved", true);
            map.put("status", STATUS_APPROVED);
            redisUpdateAuth(authId, map, KEEP_AFTER_APPROVED_SEC);
            logger.info("[테스트 승인] authId: {}", authId);
        }

        return toStatus(authId, map, now);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PEBChargeAuthResVO.Charge executeCharge(String authId) throws Exception {
        Map<String, Object> map = getAuthMap(authId);

        // 인증이 끝난 요청만 충전할 수 있다. (화면이 직접 부르더라도 서버가 다시 확인)
        if (!STATUS_APPROVED.equals(map.get("status"))) {
            throw new IllegalStateException("인증이 완료되지 않은 요청은 충전할 수 없습니다.");
        }

        // 이미 충전이 끝난 요청이면 충전을 또 하지 않고 같은 승인원장번호를 돌려준다. (재시도/새로고침 대비)
        if (map.get("aprvlLedgNo") != null) {
            return toCharge((String) map.get("aprvlLedgNo"));
        }

        // 동시에 두 번 들어와도 충전은 한 번만 하도록, 인증 요청번호 단위로 잠금을 잡은 쪽만 충전한다.
        String lockKey = String.format("%s:event:authcharge", authId);
        if (!tryLock(lockKey)) {
            // 다른 요청이 충전 중이거나 방금 끝났다. 끝났다면 그 결과를 돌려준다.
            Map<String, Object> latestMap = getAuthMap(authId);
            if (latestMap.get("aprvlLedgNo") != null) {
                return toCharge((String) latestMap.get("aprvlLedgNo"));
            }
            throw new IllegalStateException("충전을 처리하고 있어요. 잠시 후 다시 확인해주세요.");
        }

        try {
            // TODO 로컬 더미 충전: 실제 충전(토스 빌링키 결제, 포인트 적립)을 부르는 자리. 지금은 원장에 충전 내역만 직접 쌓는다.
            // 회사에서는 이 블록을 실제 충전 처리 호출로 바꾸고, 그 결과로 받은 승인원장번호를 아래 aprvlLedgNo 에 넣으면 된다.
            String mcustNo = (String) map.get("mcustNo");
            long chargeAmount = longOf(map, "chrgAmt");
            String dbNow = dao.selectDbNow();
            String aprvlLedgNo = dbNow + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));

            ledgerDao.insertDummyLedger(aprvlLedgNo, mcustNo, DUMMY_BEFORE_PNT, dbNow);
            ledgerDao.insertDummyLedgerPtc(aprvlLedgNo + "01", aprvlLedgNo, chargeAmount, dbNow);

            map.put("aprvlLedgNo", aprvlLedgNo);
            redisUpdateAuth(authId, map, KEEP_AFTER_APPROVED_SEC);
            logger.info("충전 완료 - mcustNo: {}, authId: {}, aprvlLedgNo: {}, chargeAmount: {}", mcustNo, authId, aprvlLedgNo, chargeAmount);

            return toCharge(aprvlLedgNo);
        } catch (Exception e) {
            // 충전이 안 됐으니 잠금을 풀어서 [다시 시도]가 가능하게 한다. (DB 저장은 롤백된다)
            redisTemplate.delete(lockKey);
            throw e;
        }
    }

    @Override
    public PEAAutoChargeResVO executeAutoCharge(String mcustNo, String authId) throws Exception {
        Map<String, Object> map = getAuthMap(authId);

        // 로그인한 본인의 인증 요청만 결제할 수 있다. (authId 만 알면 남의 요청으로 결제하는 것을 막는다)
        if (isBlank(mcustNo) || !mcustNo.equals(map.get("mcustNo"))) {
            throw new IllegalStateException("본인의 충전 요청이 아닙니다.");
        }
        // 인증이 끝난 요청만 결제한다. (화면이 직접 부르더라도 서버가 다시 확인)
        if (!STATUS_APPROVED.equals(map.get("status"))) {
            throw new IllegalStateException("인증이 완료되지 않은 요청은 결제할 수 없습니다.");
        }
        // 이미 결제가 끝난 요청이면 결제를 또 하지 않고 같은 결과를 돌려준다. (재시도/새로고침 대비)
        if (map.get("paymentKey") != null) {
            return toAutoChargeRes(map);
        }

        // 동시에 두 번 들어와도 결제는 한 번만 하도록, 인증 요청번호 단위로 잠금을 잡은 쪽만 결제한다.
        String lockKey = String.format("%s:event:autocharge", authId);
        if (!tryLock(lockKey)) {
            Map<String, Object> latestMap = getAuthMap(authId);
            if (latestMap.get("paymentKey") != null) {
                return toAutoChargeRes(latestMap);
            }
            throw new IllegalStateException("결제를 처리하고 있어요. 잠시 후 다시 확인해주세요.");
        }

        try {
            // 금액과 계좌순번은 요청이 아니라 인증 요청 때 Redis 에 저장해 둔 값을 쓴다. (회원번호는 위에서 본인 확인을 마친 값)
            PEAAutoChargeReq.Charge charge = new PEAAutoChargeReq.Charge();
            charge.setMcustNo(mcustNo);
            charge.setChargeAmt((int) longOf(map, "chrgAmt"));
            charge.setAcntSeq((int) longOf(map, "acntSeq"));
            charge.setOrderName(AUTO_CHARGE_ORDER_NAME);
            // TODO 회사: customerEmail/customerName 은 /autoCharge.nhd 와 같이 세션 정보로 채운다. (여기서도 @JsonIgnore 값이라 서버가 채워야 함)

            PEAAutoChargeResVO resVO = peaAutoChargeService.requestAutoCharge(charge);

            map.put("paymentKey", resVO.getPaymentKey());
            map.put("orderId", resVO.getOrderId());
            map.put("payStatus", resVO.getStatus());
            map.put("payMessage", resVO.getMessage());
            redisUpdateAuth(authId, map, KEEP_AFTER_APPROVED_SEC);
            logger.info("자동충전 결제 완료 - mcustNo: {}, authId: {}, orderId: {}", mcustNo, authId, resVO.getOrderId());
            return resVO;
        } catch (Exception e) {
            // 결제가 안 됐으니 잠금을 풀어서 [다시 시도]가 가능하게 한다.
            redisTemplate.delete(lockKey);
            throw e;
        }
    }

    /**
     * 잠금을 잡는다. 키가 없을 때만 넣고(setIfAbsent) 잡은 쪽에서만 만료 시간을 건다. 동시에 들어와도 잡는 쪽은 한 명뿐이다.
     * setIfAbsent(key, value) 와 expire 를 따로 부르는 이유: 4개짜리 setIfAbsent(key, value, timeout, unit)는 spring-data-redis 2.1 부터 있어서,
     * 그보다 낮은 버전(회사)에서도 같은 코드가 돌게 두 단계로 나눴다.
     * 두 호출 사이에 서버가 죽으면 만료 없는 키가 남을 수 있는데, 키가 인증 요청번호(UUID) 단위라 그 요청 한 건만 막힌다(다시 인증하면 새 번호).
     *
     * @return 잠금을 잡았으면 true, 이미 다른 요청이 잡고 있으면 false
     */
    private boolean tryLock(String lockKey) {
        Boolean locked = redisTemplate.opsForValue().setIfAbsent(lockKey, "1");
        if (!Boolean.TRUE.equals(locked)) {
            return false;
        }
        try {
            redisTemplate.expire(lockKey, KEEP_AFTER_APPROVED_SEC, TimeUnit.SECONDS);
        } catch (RuntimeException e) {
            redisTemplate.delete(lockKey);   // 만료를 못 걸었으면 잠금이 영원히 남지 않게 지운다
            throw e;
        }
        return true;
    }

    private PEAAutoChargeResVO toAutoChargeRes(Map<String, Object> map) {
        PEAAutoChargeResVO resVO = new PEAAutoChargeResVO();
        resVO.setMcustNo((String) map.get("mcustNo"));
        resVO.setPaymentKey((String) map.get("paymentKey"));
        resVO.setOrderId((String) map.get("orderId"));
        resVO.setStatus((String) map.get("payStatus"));
        resVO.setMessage((String) map.get("payMessage"));
        return resVO;
    }

    @Override
    public PEBChargeAuthResVO.ChargeResult getChargeResult(String mcustNo, String aprvlLedgNo) throws Exception {
        if (isBlank(mcustNo) || isBlank(aprvlLedgNo)) {
            throw new IllegalArgumentException("고객번호와 승인원장번호는 필수입니다.");
        }

        // 고객번호로 한정해서 조회한다. (남의 승인원장번호를 넣어도 이 고객의 충전 건이 아니면 안 나온다)
        Map<String, Object> ledger = ledgerDao.selectChargeLedger(mcustNo, aprvlLedgNo);
        Map<String, Object> ledgerPtc = ledgerDao.selectLatestLedgerPtc(aprvlLedgNo);

        if (ledger == null || ledgerPtc == null) {
            throw new IllegalStateException("충전 내역을 찾을 수 없습니다.");
        }

        // Oracle NUMBER 는 BigDecimal 등으로 오기 때문에 Number 로 받는다. 키는 컬럼명 그대로 대문자
        long beforePnt = ((Number) ledger.get("BEF_RMND_PNT")).longValue();
        long chargeAmount = ((Number) ledgerPtc.get("OCRN_PNT")).longValue();

        PEBChargeAuthResVO.ChargeResult resVO = new PEBChargeAuthResVO.ChargeResult();
        resVO.setAprvlLedgNo(aprvlLedgNo);
        resVO.setChargeAmount(chargeAmount);
        resVO.setBeforePnt(beforePnt);
        resVO.setAfterPnt(beforePnt + chargeAmount);
        return resVO;
    }

    private PEBChargeAuthResVO.Charge toCharge(String aprvlLedgNo) {
        PEBChargeAuthResVO.Charge resVO = new PEBChargeAuthResVO.Charge();
        resVO.setAprvlLedgNo(aprvlLedgNo);
        return resVO;
    }

    // 인증 완료 여부: 테스트 승인이거나, 인증 시작 이후 이 고객의 간편인증 이력이 한 건이라도 있으면 완료.
    // (인증 row 에는 어느 충전 요청의 인증인지가 없어서, 같은 고객이 동시에 건 요청은 인증 1번으로 모두 완료될 수 있다. 알고 감수하는 부분)
    private boolean isAuthCompleted(String authId, Map<String, Object> map) {
        if (Boolean.TRUE.equals(map.get("testApproved"))) {
            return true;
        }

        List<Map<String, Object>> certRows = dao.selectSimpCertList(
                (String) map.get("mcustNo"), (String) map.get("dbStartDtm"), VALID_SEC, CERT_PURPSE_GBCD, CERT_TYPE_GBCD);

        if (certRows.isEmpty()) {
            return false;
        }

        // 로그용으로 가장 오래된 이력의 번호를 적어 둔다 (Oracle NUMBER 는 BigDecimal 등으로 오기 때문에 Number 로 받는다. 키는 컬럼명 그대로 대문자)
        map.put("approvedCertSeq", ((Number) certRows.get(0).get("SIMP_CERT_REQN_SEQ")).longValue());
        return true;
    }

    private PEBChargeAuthResVO.Status toStatus(String authId, Map<String, Object> map, long now) {
        PEBChargeAuthResVO.Status resVO = new PEBChargeAuthResVO.Status();
        resVO.setAuthId(authId);

        if (STATUS_APPROVED.equals(map.get("status"))) {
            resVO.setStatus(STATUS_APPROVED);
            resVO.setRemainSec(0);
        } else if (isExpired(map, now)) {
            resVO.setStatus(STATUS_EXPIRED);
            resVO.setRemainSec(0);
        } else {
            long remainMillis = longOf(map, "createdAtMillis") + VALID_SEC * 1000L - now;
            resVO.setStatus(STATUS_PENDING);
            // QR 은 인증 대기 중에만 필요해서 이때만 내려준다. (승인/만료 응답에는 빠진다. 값이 없으면 BaseVo 가 응답에서 뺀다)
            resVO.setQrValue((String) map.get("qrValue"));
            // 올림해서 "0초 남았는데 아직 PENDING"인 모순을 피한다.
            resVO.setRemainSec((int) ((remainMillis + 999L) / 1000L));
        }
        return resVO;
    }

    private boolean isExpired(Map<String, Object> map, long now) {
        return now - longOf(map, "createdAtMillis") >= VALID_SEC * 1000L;
    }

    // JSON 에서 읽은 숫자는 Integer/Long 중 무엇으로 올지 정해져 있지 않아서 Number 로 받아 변환한다.
    private long longOf(Map<String, Object> map, String key) {
        return ((Number) map.get(key)).longValue();
    }

    // ── Redis 저장/조회 (회사 CUALoginCertServiceImpl 의 redisInsert / redisSelect 와 같은 구조) ──

    /**
     * 인증 요청을 Redis 에 저장하고 인증 요청번호(redisKey)를 돌려준다. (기존 redisInsert 와 같은 구조에서 암호화만 뺀 것)
     * redisKey 는 UUID 이고, 실제 Redis 키는 "{redisKey}:event:authpush" 다. 값은 JSON 문자열 그대로 저장한다.
     * 화면에는 redisKey 만 내려가고(authId), 이후 폴링은 이 값으로 조회한다.
     */
    public String redisInsertAuth(Map map) throws Exception {

        String redisKey = UUID.randomUUID().toString();

        // map.toString() 대신 JSON 으로 저장한다. (나중에 다시 객체로 읽어야 하고, Map.toString() 은 파싱할 수 없어서)
        String object = objectMapper.writeValueAsString(map);

        String key = String.format("%s:event:authpush", redisKey);

        try {

            // 값과 만료를 "지금부터 N초 뒤"(상대 시간)로 한 번에 저장한다.
            // expireAt(절대 시각)은 WAS 시계로 계산한 시각을 Redis 시계로 비교해서, 두 서버 시계가 어긋나면 그만큼 일찍/늦게 지워진다.
            redisTemplate.opsForValue().set(key, object, VALID_SEC + KEEP_AFTER_EXPIRE_SEC, TimeUnit.SECONDS);

        } catch (RedisConnectionFailureException e) {
            // 회사 코드는 printStackTrace 만 하고 redisKey 를 그대로 돌려주지만, 여기서는 그러면 Redis 가 죽어도 화면이 성공으로 알고
            // 이후 폴링이 "없는 인증"으로 끝나서, 로그를 남기고 다시 던진다. (회사와 똑같이 하려면 throw e 를 e.printStackTrace() 로)
            logger.error("충전 인증 Redis 저장 실패(연결 오류)", e);
            throw e;
        } catch (DataAccessException e) {
            logger.error("충전 인증 Redis 저장 실패", e);
            throw e;
        }

        return redisKey;
    }

    /** 이미 저장된 인증 요청(redisKey)의 값을 바꾸고 만료 시간을 다시 잡는다. (인증 완료 상태로 바꿀 때) */
    public void redisUpdateAuth(String redisKey, Map map, int ttlSec) throws Exception {

        String object = objectMapper.writeValueAsString(map);

        String key = String.format("%s:event:authpush", redisKey);

        try {

            redisTemplate.opsForValue().set(key, object, ttlSec, TimeUnit.SECONDS);

        } catch (RedisConnectionFailureException e) {
            logger.error("충전 인증 Redis 갱신 실패(연결 오류)", e);
            throw e;
        } catch (DataAccessException e) {
            logger.error("충전 인증 Redis 갱신 실패", e);
            throw e;
        }
    }

    /**
     * 인증 요청(redisKey)을 Redis 에서 읽어 JSON 문자열로 돌려준다. (기존 redisSelect 와 같은 구조)
     * 회사 redisSelect 는 읽은 뒤 키를 지우지만, 여기서는 폴링으로 여러 번 읽어야 해서 지우지 않는다. (만료는 TTL 이 처리)
     */
    public String redisSelectAuth(String redisKey) throws Exception {

        String object = "";

        String key = String.format("%s:event:authpush", redisKey);

        try {

            object = redisTemplate.opsForValue().get(key);

            if (object == null) {
                throw new IllegalStateException("존재하지 않거나 이미 지난 인증 요청입니다. 다시 시도해주세요.");
            }

        } catch (RedisConnectionFailureException e) {
            logger.error("충전 인증 Redis 조회 실패(연결 오류)", e);
            throw e;
        } catch (DataAccessException e) {
            logger.error("충전 인증 Redis 조회 실패", e);
            throw e;
        }

        return object;
    }

    // 폴링마다 쓰는 조회: Redis 에서 읽은 JSON 을 Map 으로 바꾼다.
    private Map<String, Object> getAuthMap(String authId) throws Exception {
        if (authId == null || authId.isEmpty()) {
            throw new IllegalArgumentException("인증 요청번호는 필수입니다.");
        }

        return objectMapper.readValue(redisSelectAuth(authId), new TypeReference<Map<String, Object>>() { });
    }

    // 이 고객의 충전계좌 1건 조회. 없으면(남의 계좌, 삭제된 계좌 포함) 예외.
    private PEAAutoChargeVO findChargeAccount(String mcustNo, Integer acntSeq) {
        PEAAutoChargeVO filter = new PEAAutoChargeVO();
        filter.setMcustNo(mcustNo);
        filter.setAcntSeq(acntSeq);

        List<PEAAutoChargeVO> accounts = peaAutoChargeDAO.selectChrgAcntList(filter);
        if (accounts == null || accounts.isEmpty()) {
            throw new IllegalStateException("등록된 충전계좌가 없습니다. acntSeq: " + acntSeq);
        }
        return accounts.get(0);
    }

    /**
     * QR(바코드)로 만들 값: {@code hpoint://chrgAuthPtnr?msg=표시할메세지&vlidEndDtm=만료시각}
     * <ul>
     *   <li>msg: 앱이 인증 화면에 보여줄 문구. 한글/줄바꿈/공백이 들어가서 퍼센트 인코딩(UTF-8)한다.</li>
     *   <li>vlidEndDtm: 인증 만료 시각 = 인증 시작 DB 시각 + 유효시간({@link #VALID_SEC}초). 형식 yyyyMMddHHmmss (OTC 와 같음)</li>
     * </ul>
     * 푸시 딥링크와는 따로 만든다. (푸시는 {@link #DEEP_LINK_PREFIX} + authId)
     */
    private String buildQrValue(PEAAutoChargeVO chargeAccount, int chargeAmount, long now, String dbStartDtm) throws UnsupportedEncodingException {
        String vlidEndDtm = LocalDateTime.parse(dbStartDtm, DTM_FORMAT).plusSeconds(VALID_SEC).format(DTM_FORMAT);

        // URLEncoder 는 공백을 '+' 로 바꾸는데, '+' 를 공백으로 읽지 않는 쪽도 있어서 %20 으로 통일한다.
        String encodedMsg = URLEncoder.encode(buildQrMessage(chargeAccount, chargeAmount, now), "UTF-8").replace("+", "%20");

        return QR_VALUE_PREFIX + "?msg=" + encodedMsg + "&vlidEndDtm=" + vlidEndDtm;
    }

    // QR 안내 문구: "{YYYY.MM.dd} 등록하신\n{은행명(계좌끝3자리)} 계좌에서 {충전금액}원을 충전합니다."
    private String buildQrMessage(PEAAutoChargeVO chargeAccount, int chargeAmount, long now) {
        String bankName = isBlank(chargeAccount.getBankAcntNm()) ? "" : chargeAccount.getBankAcntNm().trim();
        String acntNo = chargeAccount.getAcntNo();
        String acntNoLast3 = acntNo == null || acntNo.length() < 3 ? "" : acntNo.substring(acntNo.length() - 3);
        String accountLabel = acntNoLast3.isEmpty() ? bankName : bankName + "(" + acntNoLast3 + ")";
        // 임시 확인 TODO 설계는 "계좌를 등록한 날짜"인데 등록일시(REG_DTM)를 내려받지 않고 오늘 날짜를 쓴다. (푸시 문구와 같은 처리)
        String registeredDate = PUSH_DATE_FORMAT.format(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()));

        return String.format(Locale.KOREA, "%s 등록하신\n%s 계좌에서 %,d원을 충전합니다.", registeredDate, accountLabel, chargeAmount);
    }

    // 설계도의 앱 푸시 문구: "충전을 위한 인증 요청이 도착했어요. {YYYY.MM.DD}에 등록하신 {우리 ****7392} 계좌에서 {N}원을 충전합니다."
    private String buildPushMessage(PEAAutoChargeVO chargeAccount, int chargeAmount, long now) {
        // 설계도 푸시 문구는 은행명을 "우리"처럼 줄여서 쓴다. "우리은행"으로 저장돼 있으면 뒤의 "은행"을 뗀다. (은행명이 없으면 생략)
        String bankName = isBlank(chargeAccount.getBankAcntNm()) ? "" : stripBankSuffix(chargeAccount.getBankAcntNm()) + " ";
        String acntNo = chargeAccount.getAcntNo();
        String acntNoLast4 = acntNo == null || acntNo.length() < 4 ? "" : acntNo.substring(acntNo.length() - 4);
        // 임시 확인 TODO 설계도는 "계좌를 등록한 날짜"인데 등록일시(REG_DTM)를 내려받지 않고 오늘 날짜를 쓴다.
        String registeredDate = PUSH_DATE_FORMAT.format(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()));

        return String.format(Locale.KOREA,
                "충전을 위한 인증 요청이 도착했어요. %s에 등록하신 %s****%s 계좌에서 %,d원을 충전합니다.",
                registeredDate, bankName, acntNoLast4, chargeAmount);
    }

    private String stripBankSuffix(String bankName) {
        String trimmed = bankName.trim();
        return trimmed.length() > 2 && trimmed.endsWith("은행") ? trimmed.substring(0, trimmed.length() - 2) : trimmed;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
