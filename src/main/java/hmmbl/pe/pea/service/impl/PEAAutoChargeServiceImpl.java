package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.TossChargeFailReason;
import hmmbl.pe.pea.PayMethod;
import hmmbl.pe.pea.exception.AutoChargeException;
import hmmbl.pe.pea.service.PEAAutoChargeAlimtalkSender;
import hmmbl.pe.pea.service.PEAAutoChargeService;
import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.service.dao.PEAOtcDAO;
import hmmbl.pe.pea.AutoChargeAmtType;
import hmmbl.pe.pea.util.PEAAutoChargeUtil;
import hmmbl.pe.pea.vo.CustInfoVO;
import hmmbl.pe.pea.vo.PEAAutoChargeReq;
import hmmbl.pe.pea.vo.PEAAutoChargeResVO;
import hmmbl.pe.pea.vo.PEAAutoChargeVO;
import hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO;
import hmmbl.pe.pea.vo.PEAAutoChrgReqnHisVO;
import hmmbl.pe.pea.vo.PEAPntAutoChrgHisVO;
import hmmbl.pe.pea.vo.PEAPntInfVO;
import hmmbl.pe.pea.vo.PEAPntPriorityVO;
import hmmbl.pe.pea.vo.PEAPntPrtyChgHisVO;
import hmmbl.pe.pea.vo.PEARsvChrgReqDtlVO;
import lombok.RequiredArgsConstructor;
import org.json.simple.JSONObject;
import org.json.simple.JSONArray;
import org.json.simple.parser.JSONParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.servlet.http.HttpServletRequest;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PEAAutoChargeServiceImpl implements PEAAutoChargeService {

    private static final Logger logger = LoggerFactory.getLogger(PEAAutoChargeServiceImpl.class);

    // 프로퍼티(@Value) 대신 직접 할당으로 사용. 오타 정정: tosspaymnents(X) -> tosspayments(O)
    private String tossApiHost = "https://api.tosspayments.com";
    private static final String BILLING_AUTH_PATH    = "/v1/billing/authorizations/issue";
    private static final String BILLING_PAYMENT_PATH = "/v1/billing/";
    private static final String PAYMENT_PATH         = "/v1/payments/";

    private static final String TOSS_SECRET_KEY_ENV = "TOSS_SECRET_KEY";

    // [테스트 전용] 요청 body 의 tossTestCode(예: REJECT_ACCOUNT_PAYMENT=잔액부족)가 있으면, 토스 빌링 결제 요청에 이 헤더로 실어 보내 토스가 그 에러로 실패 응답하게 한다.
    // 토스는 이 헤더를 테스트 키(test_sk_…)일 때만 인정하고 실제 키에서는 무시한다. 그래도 실수로 운영에서 동작하지 않도록 코드에서도 테스트 키일 때만 붙인다.
    private static final String TOSS_TEST_CODE_HEADER = "TossPayments-Test-Code";

    // 빌링키 삭제(DELETE /v1/billing/{billingKey})를 이미 삭제된 키로 다시 호출했을 때 토스가 주는 에러 code (HTTP 400, message: 이미 삭제된 빌링키입니다.)
    private static final String TOSS_CODE_ALREADY_REMOVED_BILLING_KEY = "ALREADY_REMOVED_BILLING_KEY";

    private static final String POS_ORDER_ID_PREFIX = "POS_"; // autoChargePos 의 토스 orderId = POS_ + 결제KEY

    // 난수 결제KEY 테이블(AP_AUTO_CHRG_REQN_HIS) 응답코드. 성공은 0000, 실패는 던진 예외의 코드(AutoChargeException.errCd)를 그대로 쓴다.
    private static final String RESP_CD_SUCCESS = "0000";
    private static final String RESP_CD_FAIL_DEFAULT = "9999"; // 코드가 없는 예외(검증 실패 등)일 때

    // 토스 서버와 통신 자체가 실패(연결/응답 시간 초과 등)했을 때 postJson/deleteJson 이 던지는 AutoChargeException.errCd
    private static final String CONN_ERROR_CD = "CONN_ERROR";
    private static final String BILLING_FAILED_CD = "BILLING_FAILED";   // 응답 코드가 정해지지 않은 결제 실패
    private static final String AUTO_CHRG_OFF_CD = "AUTO_CHRG_OFF";   // 자동충전 미설정 (결제 요청 전 차단)

    // 토스 빌링키 발급 이력(성공/실패)에 남기는 값
    private static final String BILLING_KEY_ISSUE_SUCCESS_MSG = "빌링키 발급 성공"; // 성공 시 RESP_MSG
    private static final String CERT_APRVL_GBCD_TOSS = "05";                      // CERT_APRVL_GBCD (공통코드 CERT_APRVL_GBCD 참고)
    // 난수 결제KEY 테이블 컬럼 크기(BYTE). 한글은 UTF-8 3바이트라 글자 수가 아니라 바이트로 잘라야 한다.
    // 난수 테이블은 응답코드/응답메시지만 갱신한다 (그래서 이 둘만 바이트 기준으로 자른다).
    private static final int REQN_RESP_CD_BYTES = 200;
    private static final int REQN_RESP_MSG_BYTES = 510;
    private static final int HIS_ERR_MSG_BYTES = 300; // AP_CUST_PNT_AUTO_CHRG_HIS.ERR_MSG_CNTN
    //TOSS_SECRET_KEY=test_sk_eqRGgYO1r5jywQJZqn518QnN2Eya
//    TOSS_SECRET_KEY=test_sk_DpexMgkW36oknkdeNL6BVGbR5ozO

    // 문서(AP_CUST_PNT_AUTO_CHRG_HIS.md) 참조
    private static final String CHRG_TYPE_AUTO    = "01"; // 충전유형구분코드: 자동
    // 임시 확인
    private static final String RSV_GBCD_NA       = "00"; // 예약충전 전용 구분코드: 자동충전 건은 해당없음
    // 문서(공통코드.md, PROC_RST_GBCD) 참조. PROC_RST_GBCD는 "이 요청 자체가 성공/실패했는지"만 나타내는
    // 이진값이고(03=취소는 미확인 임시값이라 실존하지 않음, 삭제됨), 충전/취소 구분은 TRAN_TYPE_GBCD로 별도 표기한다.
    private static final String PROC_RST_SUCCESS  = "01"; // 처리결과구분코드: 성공
    // 문서(공통코드.md, PROC_RST_GBCD) 참조
    private static final String PROC_RST_FAIL     = "02"; // 처리결과구분코드: 실패

    // AP_CUST_PNT_AUTO_CHRG_HIS.TRAN_TYPE_GBCD (2026-09-30 컬럼 추가) - 충전/취소 이력 구분용
    private static final String TRAN_TYPE_CHRG        = "10"; // 거래유형구분코드: 적립(충전)
    private static final String TRAN_TYPE_CHRG_CANCEL = "20"; // 거래유형구분코드: 적립취소(충전취소)
    private static final String TRAN_TYPE_USE_CANCEL  = "40"; // 거래유형구분코드: 사용취소 (난수 테이블 POS 사용취소 행. 10/20/40 모두 AP_AUTO_CHRG_REQN_HIS 기준)
    static final String KEY_APRVL_LEDG_NO = "aprvlLedgNo"; // 나이스 keyMap/hisParams 의 승인원장번호 키 (AP_CUST_PNT_AUTO_CHRG_HIS.APRVL_LEDG_NO, VARCHAR2(18))
    private static final String POS_CANCEL_REASON_DEFAULT = "POS 사용취소";

    // 문서(공통코드.md, RSV_CHRG_PRD_GBCD - 실컬럼명은 RSV_CHRG_PRID_GBCD) 참조
    // 2026-09 실제 데이터 확인 결과 01=매주, 02=매월로 확인됨 (기존 문서엔 반대로 잘못 적혀있었음, 정정)
    private static final String RSV_CHRG_MTHD_BAL     = "01"; // 예약충전방법구분코드: 금액부족
    private static final String RSV_CHRG_MTHD_SCHD    = "02"; // 예약충전방법구분코드: 지정일
    private static final String RSV_CHRG_PRID_WEEKLY  = "01"; // 예약충전주기구분코드: 매주
    private static final String RSV_CHRG_PRID_MONTHLY = "02"; // 예약충전주기구분코드: 매월
    private static final DateTimeFormatter YYYYMMDD_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    private final PEAAutoChargeDAO peaAutoChargeDAO;
    // 토스 결제 요청용 고객명/이메일 조회(selectCustInfo)를 PEAOtc 쪽과 공용으로 쓰기 위해 의존.
    private final PEAOtcDAO peaOtcDAO;

    // 자동충전 실패 알림톡 발송. 기존 단위테스트가 생성자(dao, otcDao)로 서비스를 만들고 있어 생성자 주입이 아니라 필드 주입으로 둔다.
    // 테스트에서는 null 이면 알림톡을 보내지 않는다.
    @Autowired
    PEAAutoChargeAlimtalkSender alimtalkSender;

    /** 빌링키 발급 및 저장. */
    @Override
    public PEAAutoChargeResVO issueBillingKey(PEAAutoChargeReq.BillingAuthIssue reqVO, HttpServletRequest request) throws Exception {
        logger.debug("issueBillingKey start");

        PayMethod payMethod = PayMethod.of(reqVO.getPayMethod());
        logger.debug("issueBillingKey payMethod: {}", payMethod);

        String secretKey = getTossSecretKey();
        if (secretKey == null || secretKey.isEmpty()) {
            throw new IllegalStateException("토스 시크릿키 환경변수(" + TOSS_SECRET_KEY_ENV + ")가 설정되지 않았습니다.");
        }

        JSONObject requestBody = new JSONObject();
        requestBody.put("authKey",     reqVO.getAuthKey());
        requestBody.put("customerKey", reqVO.getCustomerKey());

        JSONObject tossRes = postJson(tossApiHost + BILLING_AUTH_PATH, secretKey, requestBody);

        int statusCode = (Integer) tossRes.get("statusCode");
        if (statusCode < 200 || statusCode >= 300) {
            logger.error("토스 빌링키 발급 실패 - status: {}, body: {}", statusCode, tossRes);
            // Exception 을 던지기 전에 토스 실패 이력을 남긴다. (토스 에러객체: code / message)
            saveTossBillingKeyHis(buildBillingKeyFailHis(reqVO.getMcustNo(), tossRes));
            throw new IllegalStateException("토스 빌링키 발급에 실패했습니다.");
        }

        String billingKey = (String) tossRes.get("billingKey");
        logger.info("토스 빌링키 발급 완료 - mcustNo: {}", reqVO.getMcustNo());

        // transfers[0] - 계좌이체 빌링키 발급 응답에만 포함됨 (bankCode, bankName, bankAccountNumber(마스킹))
        JSONArray transfers = (JSONArray) tossRes.get("transfers");
        if (transfers == null || transfers.isEmpty()) {
            logger.error("토스 응답에 계좌 정보(transfers)가 없습니다 - mcustNo: {}", reqVO.getMcustNo());
            throw new IllegalStateException("토스 응답에 계좌 정보가 없습니다.");
        }
        JSONObject transfer = (JSONObject) transfers.get(0);
        String bankGbcd = (String) transfer.get("bankCode");
        String bankAcntNm = (String) transfer.get("bankName");
        String acntNo = (String) transfer.get("bankAccountNumber");

        // 빌링키 발급 성공 이력. (billingKey 는 이력에 넣지 않는다)
        saveTossBillingKeyHis(buildBillingKeyOkHis(reqVO.getMcustNo(), statusCode, bankGbcd));

        // 고칠 부분
        Map<String, Object> maxAcntSeqMap = peaAutoChargeDAO.selectMaxAcntSeq(reqVO.getMcustNo());
        Number maxAcntSeq = maxAcntSeqMap == null ? null : (Number) maxAcntSeqMap.get("ACNT_SEQ");
        int acntSeq = maxAcntSeq == null ? 1 : maxAcntSeq.intValue() + 1;

        Map<String, Object> acntMap = new HashMap<>();
        acntMap.put("mcustNo", reqVO.getMcustNo());
        acntMap.put("custKey", reqVO.getCustomerKey());
        acntMap.put("billKey", billingKey);
        acntMap.put("bankGbcd", bankGbcd);
        acntMap.put("bankAcntNm", bankAcntNm);
        acntMap.put("acntNo", acntNo);
        acntMap.put("acntSeq", acntSeq);
        // 임시 확인 TODO 세션 로그인 정보(등록자ID)로 교체 필요. 현재는 임시값.
        acntMap.put("rgstId", reqVO.getMcustNo());
        acntMap.put("rgstIp", request.getRemoteAddr());
        acntMap.put("chgpId", reqVO.getMcustNo());
        acntMap.put("chgpIp", request.getRemoteAddr());
        peaAutoChargeDAO.insertChrgAcnt(acntMap);

        // 자동충전 화면에서 등록한 경우: 새로 발급한 계좌를 자동충전 신청내역의 1순위로 자동 등록한다.
        // 이미 1순위에 다른 계좌가 있으면 그 계좌를 2순위로 밀어내고(기존 2순위는 버림) 새 계좌를 1순위에 넣는다.
        // 예약충전 화면에서 등록한 경우(rsvChrgYn=Y): 자동충전 1/2순위는 건드리지 않고 계좌만 등록한다.
        if ("Y".equals(reqVO.getRsvChrgYn())) {
            logger.debug("issueBillingKey - 예약충전 화면 등록이라 자동충전 순위 변경 생략, acntSeq: {}", acntSeq);
        } else {
            registerNewAcntAsAutoChrgPriority1(reqVO.getMcustNo(), acntSeq, request.getRemoteAddr());
        }

        PEAAutoChargeResVO resVO = new PEAAutoChargeResVO();
        resVO.setMcustNo(reqVO.getMcustNo());

        logger.debug("issueBillingKey end");
        return resVO;
    }

    // ===== 토스 빌링키 발급 이력 (성공/실패) =====
    // 이력 컬럼 값 규칙:
    //   RESP_CD            : 성공 = 토스 응답의 statusCode / 실패 = 토스 에러객체의 code     (billingKey 를 넣으면 안 된다)
    //   RESP_MSG           : 성공 = '빌링키 발급 성공'  / 실패 = 토스 에러객체의 message
    //   ACNT_TRSF_BANK_CD  : 성공 = 토스 응답의 bankCode (실패 시에는 없음)
    //   CERT_APRVL_GBCD    : '05' (공통코드 CERT_APRVL_GBCD)
    // 토스 에러객체: https://docs.tosspayments.com/reference/using-api/req-res (에러 객체)

    /** 빌링키 발급 성공 이력 값. */
    private Map<String, Object> buildBillingKeyOkHis(String mcustNo, int statusCode, String bankCode) {
        Map<String, Object> hisMap = new HashMap<>();
        hisMap.put("mcustNo", mcustNo);
        hisMap.put("respCd", String.valueOf(statusCode));
        hisMap.put("respMsg", BILLING_KEY_ISSUE_SUCCESS_MSG);
        hisMap.put("acntTrsfBankCd", bankCode);
        hisMap.put("certAprvlGbcd", CERT_APRVL_GBCD_TOSS);
        return hisMap;
    }

    /** 빌링키 발급 실패 이력 값. 토스 에러객체의 code / message 를 쓴다. (code 가 없으면 HTTP 상태코드) */
    private Map<String, Object> buildBillingKeyFailHis(String mcustNo, JSONObject tossErrorRes) {
        String errCode = (String) tossErrorRes.get("code");
        String errMessage = (String) tossErrorRes.get("message");

        Map<String, Object> hisMap = new HashMap<>();
        hisMap.put("mcustNo", mcustNo);
        hisMap.put("respCd", hasText(errCode) ? errCode : String.valueOf(tossErrorRes.get("statusCode")));
        hisMap.put("respMsg", errMessage);
        hisMap.put("acntTrsfBankCd", null);
        hisMap.put("certAprvlGbcd", CERT_APRVL_GBCD_TOSS);
        return hisMap;
    }

    /**
     * 토스 빌링키 발급 이력 적재 자리(껍데기). 실제 INSERT 는 회사 프로젝트에서 채운다.
     * 이력 적재가 실패해도 원래 흐름(성공 처리 / 실패 예외)을 바꾸지 않도록 예외를 삼키고 로그만 남긴다.
     * package-private: 단위테스트에서 오버라이드해서 이력 값을 확인한다.
     */
    void saveTossBillingKeyHis(Map<String, Object> hisMap) {
        try {
            // TODO(회사) 여기서 토스 빌링키 발급 이력 테이블에 INSERT (hisMap: mcustNo, respCd, respMsg, acntTrsfBankCd, certAprvlGbcd)
            //   - RESP_CD / RESP_MSG / ACNT_TRSF_BANK_CD / CERT_APRVL_GBCD 컬럼 값은 위 규칙대로 hisMap 에 이미 들어 있다.
            //   - 컬럼 길이를 넘을 수 있는 respMsg 는 truncateBytes 로 자를 것 (컬럼 길이는 회사 테이블 기준).
            logger.info("[토스 빌링키 발급 이력 적재 자리] {}", hisMap);
        } catch (Exception e) {
            logger.error("토스 빌링키 발급 이력 적재 실패 - {}", hisMap, e);
        }
    }

    /**
     * 빌링키 발급으로 새로 등록된 계좌(newAcntSeq)를 자동충전 신청내역(AP_CUST_AUTO_CHRG_REQ_DTL)의
     * 1순위(PTY1_ACNT_SEQ)로 세팅한다.
     *
     * <ul>
     *   <li>신청내역이 없으면 신규 생성. (PTY2 는 NOT NULL 이라 새 계좌로 동일하게 채움)</li>
     *   <li>신청내역이 있고 1순위가 다른 계좌면: 기존 1순위 → 2순위로 이동, 새 계좌 → 1순위. (기존 2순위는 버림)</li>
     * </ul>
     *
     * 결정 사항:
     *   - 신규 생성 시 AUTO_CHRG_YN 은 'N'. (계좌만 등록, 자동충전 사용 활성화는 setAutoCharge 로 별도)
     *   - 트랜잭션(@Transactional)은 걸지 않음. 이 클래스의 기존 스타일과 동일하며, 실패 시 재시도로 정리 가능한
     *     수준이라 결제/취소 같은 원자성 필요 로직에만 트랜잭션을 쓰기로 함.
     *
     * TODO 팀 확인:
     *   - PTY2_ACNT_SEQ 가 NOT NULL 이라 2순위 계좌가 없을 때 1순위와 동일 값을 넣는 게 맞는지
     *     (컬럼을 nullable 로 바꾸는 게 맞는지) — 스키마 정책 확인 필요.
     */
    private void registerNewAcntAsAutoChrgPriority1(String mcustNo, int newAcntSeq, String remoteAddr) {
        PEAAutoChrgReqDtlVO existing = peaAutoChargeDAO.selectAutoChrgReqDtl(mcustNo);

        PEAAutoChrgReqDtlVO reqDtlVO = new PEAAutoChrgReqDtlVO();
        reqDtlVO.setMcustNo(mcustNo);
        reqDtlVO.setPty1AcntSeq(newAcntSeq);
        // 임시 확인 TODO 세션 로그인 정보(변경자ID)로 교체 필요. 현재는 임시값.
        reqDtlVO.setChgpId(mcustNo);
        reqDtlVO.setChgpIp(remoteAddr);

        if (existing == null) {
            // 신규: 계좌만 등록된 상태. 자동충전 사용은 아직 안 함.
            reqDtlVO.setAutoChrgYn("N");
            reqDtlVO.setPty2AcntSeq(newAcntSeq); // PTY2 NOT NULL - 2순위 계좌가 아직 없어 1순위와 동일하게
            reqDtlVO.setRgstId(mcustNo);
            reqDtlVO.setRgstIp(remoteAddr);
            peaAutoChargeDAO.insertAutoChrgReqDtl(reqDtlVO);
            logger.debug("registerNewAcntAsAutoChrgPriority1 - 신규 생성, pty1={}", newAcntSeq);
            return;
        }

        // 기존 1순위를 2순위로 밀어내고, 새 계좌를 1순위로. (기존 2순위는 버림)
        // PTY1_ACNT_SEQ 는 NOT NULL 이고 새 계좌 seq 는 항상 max+1 이라, 기존 1순위는 반드시 존재하고 새 계좌와 다르다.
        reqDtlVO.setAutoChrgYn(existing.getAutoChrgYn()); // 사용여부는 유지
        reqDtlVO.setPty2AcntSeq(existing.getPty1AcntSeq());
        peaAutoChargeDAO.updateAutoChrgReqDtl(reqDtlVO);
        logger.debug("registerNewAcntAsAutoChrgPriority1 - 갱신, pty1={} -> {}, pty2={}",
                existing.getPty1AcntSeq(), newAcntSeq, reqDtlVO.getPty2AcntSeq());
    }

    /**
     * 자동충전 결제 요청. 난수 결제KEY(POS) 요청(reqVO.stlmKey 있음)이면 결제 결과를 난수 테이블에도 갱신한다:
     * 토스 승인 직후 결제키 → 최종 성공(0000)/실패(예외 코드). 실패는 어느 단계에서 났든 여기서 한 번에 기록한다.
     */
    @Override
    public PEAAutoChargeResVO requestAutoCharge(PEAAutoChargeReq.Charge reqVO) throws Exception {
        try {
            return processAutoCharge(reqVO);
        } catch (Exception e) {
            updateReqnHisFail(reqVO, e);
            throw e;
        }
    }

    private PEAAutoChargeResVO processAutoCharge(PEAAutoChargeReq.Charge reqVO) throws Exception {
        logger.debug("requestAutoCharge start");

        // 결제수단은 항상 자동충전용 빌링(PayMethod.BILL_AUTO)이라 요청으로 받지 않는다.
        // reqVO 의 mcustNo/customerEmail/customerName 은 호출하는 쪽이 채워서 넘긴다
        // (회사: 일반 API 는 세션(로그인) 정보, POS 는 selectAutoChrgTargetInfo 가 난수 결제KEY → DB 조회).

        // 자동충전이 설정(AP_CUST_AUTO_CHRG_REQ_DTL.AUTO_CHRG_YN='Y')돼 있어야 결제한다. 설정 이력이 없거나 'Y'가 아니면 막는다.
        // 설정을 해제해도 1/2순위 계좌는 남아 있어서(selectBillingKey 는 이 값을 보지 않음) 화면 팝업만으로는 직접 호출을 막지 못한다.
        // 결제 요청 전에 막는 거라 결제 이력은 남기지 않는다(난수 결제KEY 요청이면 requestAutoCharge 가 실패 코드를 남긴다).
        PEAAutoChrgReqDtlVO autoChrgReqDtl = peaAutoChargeDAO.selectAutoChrgReqDtl(reqVO.getMcustNo());
        if (autoChrgReqDtl == null || !"Y".equals(autoChrgReqDtl.getAutoChrgYn())) {
            logger.warn("자동충전 미설정 고객의 결제 요청 차단 - mcustNo: {}", reqVO.getMcustNo());
            throw new AutoChargeException(AUTO_CHRG_OFF_CD, "자동충전이 설정되어 있지 않습니다.");
        }

        // acntSeq가 있으면 그 계좌 1건, 없으면 1순위/2순위 전체가 1순위 먼저 정렬돼 내려온다(최대 2건).
        // 1순위 토스 결제가 실패하면 2순위로 한 번 더 시도한다(아래 for 문). acntSeq 를 지정한 요청은 그 계좌 1건만 시도한다.
        List<PEAAutoChargeVO> billingAcnts = validationBillingKey(reqVO.getMcustNo(), reqVO.getAcntSeq());

        // AVLB_PNT(가용포인트)는 한도(50만/200만) - 현재잔액이 이미 반영되어 나오는 값이라
        // 최대충전가능금액으로 그대로 쓰면 된다. 행이 없으면(포인트 이력 없음) 0으로 처리한다.
        Integer avlbPnt = peaAutoChargeDAO.selectAvlbPnt(reqVO.getMcustNo());
        int maxChargeableAmt = avlbPnt == null ? 0 : avlbPnt;
        // 산정 방식은 요청 경로가 정한다: /autoCharge = EXACT(요청금액 그대로, 1,000원 단위 검증), /autoChargePos = ROUND_UP_10K(1만 원 단위 올림)
        int chargeAmt = PEAAutoChargeUtil.calculateChargeAmount(reqVO.getChargeAmtType(), reqVO.getChargeAmt(), maxChargeableAmt);
        logger.info("자동충전 금액 산정 완료 - mcustNo: {}, 방식: {}, 요청금액: {}, 최대충전가능금액(가용포인트): {}, 충전금액: {}",
                reqVO.getMcustNo(), reqVO.getChargeAmtType(), reqVO.getChargeAmt(), maxChargeableAmt, chargeAmt);

        // 1순위 → 2순위 순으로 토스 결제를 시도한다. 한 계좌라도 성공하면 그 계좌로 이후 단계(나이스 충전)를 진행한다.
        // 실패한 계좌마다 실패 이력을 남기고, 마지막 계좌까지 실패하면 그 실패를 던진다.
        // 결제 승인 타임아웃(CONN_ERROR)은 토스에서 결제가 됐을 수 있어 다른 계좌로 다시 결제하면 이중 결제가 되므로 넘어가지 않고 바로 던진다.
        PEAAutoChargeVO billingAcnt = null;
        JSONObject tossPayment = null;
        for (int i = 0; i < billingAcnts.size(); i++) {
            PEAAutoChargeVO candidate = billingAcnts.get(i);
            boolean lastCandidate = i == billingAcnts.size() - 1;
            try {
                // 다음 계좌로 넘어갈 실패는 고객 알림톡을 보내지 않는다(2순위로 성공하면 실패 안내가 나가면 안 됨)
                tossPayment = requestTossBillingPayment(candidate, reqVO, chargeAmt, lastCandidate);
                billingAcnt = candidate;
                break;
            } catch (Exception e) {
                Map<String, Object> failHisParams = new HashMap<>();
                failHisParams.put("mcustNo", reqVO.getMcustNo());
                failHisParams.put("tranTypeGbcd", TRAN_TYPE_CHRG);
                failHisParams.put("acntSeq", candidate.getAcntSeq());
                failHisParams.put("bankGbcd", candidate.getBankGbcd());
                failHisParams.put("acntNo", candidate.getAcntNo());
                failHisParams.put("bankAcntNm", candidate.getBankAcntNm());
                failHisParams.put("realChrgAmt", 0);
                failHisParams.put("procRstGbcd", PROC_RST_FAIL);
                failHisParams.put("errMsgCntn", e.getMessage());
                insertAutoChrgHis(failHisParams);

                String errCd = e instanceof AutoChargeException ? ((AutoChargeException) e).getErrCd() : BILLING_FAILED_CD;
                String message = String.format("자동충전 결제 실패 (acntSeq=%d) - %s", candidate.getAcntSeq(), e.getMessage());
                boolean timeout = CONN_ERROR_CD.equals(errCd);
                if (lastCandidate || timeout) {
                    throw new AutoChargeException(errCd, message, e);
                }
                logger.warn("자동충전 결제 실패, 다음 순위 계좌로 재시도 - mcustNo: {}, 실패 acntSeq: {}, 사유: {}",
                        reqVO.getMcustNo(), candidate.getAcntSeq(), e.getMessage());
            }
        }

        Map<String, Object> hisParams = new HashMap<>();
        hisParams.put("mcustNo", reqVO.getMcustNo());
        hisParams.put("tranTypeGbcd", TRAN_TYPE_CHRG);
        hisParams.put("acntSeq", billingAcnt.getAcntSeq());
        hisParams.put("bankGbcd", billingAcnt.getBankGbcd());
        hisParams.put("acntNo", billingAcnt.getAcntNo());
        hisParams.put("bankAcntNm", billingAcnt.getBankAcntNm());

        String paymentKey = (String) tossPayment.get("paymentKey");
        String orderId = (String) tossPayment.get("orderId");
        Number totalAmount = (Number) tossPayment.get("totalAmount");
        int realChrgAmt = totalAmount == null ? chargeAmt : totalAmount.intValue();
        hisParams.put("paymentKey", paymentKey);
        hisParams.put("orderId", orderId);
        hisParams.put("realChrgAmt", realChrgAmt);

        // 토스 승인 직후 결제키를 난수 테이블에 먼저 남긴다 - 나이스 단계에서 장애가 나도 토스 결제를 추적할 수 있게
        updateReqnHisToss(reqVO, paymentKey);

        // 나이스가 응답으로 돌려주는 키(승인원장번호 등)를 keyMap 에 담아 오면 hisParams 로 옮겨 이력 저장 때 같이 남긴다.
        Map<String, Object> keyMap = new HashMap<>();
        String niceAprvlNo = requestNiceCharge(reqVO.getMcustNo(), realChrgAmt, keyMap);
        hisParams.put(KEY_APRVL_LEDG_NO, keyMap.get(KEY_APRVL_LEDG_NO));
        if (!hasText(niceAprvlNo)) {
            String errMsg = "NICE 포인트 충전 실패";
            try {
                requestTossPaymentCancel(paymentKey, "NICE 포인트 충전 실패로 인한 자동 취소");
            } catch (Exception cancelEx) {
                logger.error("NICE 충전 실패 후 토스 결제 취소도 실패 - paymentKey: {}", paymentKey, cancelEx);
                errMsg = "NICE 포인트 충전 실패, 토스 결제 취소도 실패: " + cancelEx.getMessage();
            }
            hisParams.put("procRstGbcd", PROC_RST_FAIL);
            hisParams.put("errCd", "NICE_FAIL");
            hisParams.put("errMsgCntn", errMsg);
            insertAutoChrgHis(hisParams);
            throw new AutoChargeException("NICE_FAIL", errMsg);
        }

        hisParams.put("procRstGbcd", PROC_RST_SUCCESS);
        insertAutoChrgHis(hisParams);
        updateReqnHisFinal(reqVO, niceAprvlNo, realChrgAmt);

        PEAAutoChargeResVO resVO = new PEAAutoChargeResVO();
        resVO.setMcustNo(billingAcnt.getMcustNo());
        resVO.setBillKey(billingAcnt.getBillKey());
        resVO.setPaymentKey(paymentKey);
        resVO.setOrderId(orderId);
        resVO.setStatus((String) tossPayment.get("status"));
        resVO.setMessage("자동충전 결제 요청 완료");

        logger.debug("requestAutoCharge end");
        return resVO;
    }

    // ===== 난수 결제KEY 테이블(AP_AUTO_CHRG_REQN_HIS) 결과 갱신 - C 개발자가 이 테이블의 RESP_CD 로 결제 성공 여부를 확인한다 =====
    // 새 행을 쌓지 않는다(취소 행/upsert 없음). 이번 호출(stlmKey)의 적립(10) 행에 결과를 남긴다.

    /** 토스 승인 직후: 제휴사거래ID(토스 paymentKey)만 먼저 저장. ID 라 자르지 않는다 - 잘린 키가 저장되면 틀린 값이 된다. */
    private void updateReqnHisToss(PEAAutoChargeReq.Charge reqVO, String paymentKey) {
        PEAAutoChrgReqnHisVO vo = newReqnHisVO(reqVO);
        if (vo == null) {
            return;
        }
        vo.setAlcoTranId(paymentKey);
        updateAutoChrgReqnHis(vo, "토스 결제키 저장");
    }

    /** 최종 성공: 나이스 충전 승인번호 + 실충전금액 + 응답코드 0000 + 응답메시지. 승인번호는 ID 라 자르지 않는다. */
    private void updateReqnHisFinal(PEAAutoChargeReq.Charge reqVO, String niceAprvlNo, int realChrgAmt) {
        PEAAutoChrgReqnHisVO vo = newReqnHisVO(reqVO);
        if (vo == null) {
            return;
        }
        vo.setAlcoChrgAprvlNo(niceAprvlNo);
        vo.setRealChrgAmt(realChrgAmt);
        vo.setRespCd(RESP_CD_SUCCESS);
        vo.setRespMsg("자동충전 결제 완료");
        updateAutoChrgReqnHis(vo, "최종 성공 저장");
    }

    /** 최종 실패: 응답코드는 던진 예외의 코드(AutoChargeException.errCd), 없으면 9999. 어느 단계에서 났든 여기서 한 번에 기록한다. */
    private void updateReqnHisFail(PEAAutoChargeReq.Charge reqVO, Exception e) {
        PEAAutoChrgReqnHisVO vo = newReqnHisVO(reqVO);
        if (vo == null) {
            return;
        }
        String errCd = e instanceof AutoChargeException ? ((AutoChargeException) e).getErrCd() : null;
        vo.setRespCd(truncateBytes(hasText(errCd) ? errCd : RESP_CD_FAIL_DEFAULT, REQN_RESP_CD_BYTES));
        vo.setRespMsg(truncateBytes(e.getMessage(), REQN_RESP_MSG_BYTES));
        updateAutoChrgReqnHis(vo, "최종 실패 저장");
    }

    /** 난수 결제KEY 요청이 아니면(stlmKey 없음) null. */
    private PEAAutoChrgReqnHisVO newReqnHisVO(PEAAutoChargeReq.Charge reqVO) {
        if (reqVO == null) {
            return null;
        }
        return newReqnHisVO(reqVO.getStlmKey(), reqVO.getMcustNo(), TRAN_TYPE_CHRG);   // 적립(10) 행에 결과를 남긴다
    }

    /** stlmKey 가 없으면(난수 결제KEY 요청이 아니면) null. 갱신할 행은 stlmKey + 거래유형 + 고객번호로 특정한다. */
    private PEAAutoChrgReqnHisVO newReqnHisVO(String stlmKey, String mcustNo, String tranTypeGbcd) {
        if (!hasText(stlmKey)) {
            return null;
        }
        PEAAutoChrgReqnHisVO vo = new PEAAutoChrgReqnHisVO();
        vo.setStlmKey(stlmKey);
        vo.setTranTypeGbcd(tranTypeGbcd);
        vo.setMcustNo(mcustNo);
        // 임시 확인 TODO 세션 로그인 정보(변경자ID)로 교체 필요. 현재는 임시값.
        vo.setChgpId(mcustNo);
        return vo;
    }

    /** 갱신 실패/0건이 이미 끝난 결제를 되돌리거나 원래 예외를 가리면 안 되므로 로그만 남긴다. */
    private void updateAutoChrgReqnHis(PEAAutoChrgReqnHisVO vo, String label) {
        try {
            int updated = peaAutoChargeDAO.updateAutoChrgReqnHis(vo);
            if (updated == 0) {
                logger.error("난수 결제KEY 테이블 갱신 0건({}) - 이미 결과가 기록됐거나 키/고객이 다름. stlmKey: {}, mcustNo: {}",
                        label, vo.getStlmKey(), vo.getMcustNo());
            }
        } catch (Exception ex) {
            logger.error("난수 결제KEY 테이블 갱신 실패({}) - stlmKey: {}, mcustNo: {}, alcoTranId: {}, alcoChrgAprvlNo: {}, respCd: {}",
                    label, vo.getStlmKey(), vo.getMcustNo(), vo.getAlcoTranId(), vo.getAlcoChrgAprvlNo(), vo.getRespCd(), ex);
        }
    }

    /**
     * POS 승인 서버(C)용 충전 대상 조회. 흐름: C 가 난수 결제KEY + 충전금액을 AP_AUTO_CHRG_REQN_HIS 에 저장 →
     * autoChargePos API 호출(mcustNo, stlmKey) → 컨트롤러가 이 메서드로 Charge 를 채움 → requestAutoCharge 호출.
     * 호출자가 금액을 넘기지 못하게 충전금액은 DB 값만 쓴다. mcustNo 도 난수 결제KEY 로 조회한 값을 쓰고(요청의 mcustNo 는 선택),
     * 토스 결제 요청용 고객명/이메일은 CU_CUST_INF 에서 조회해 Charge 에 채운다 (없는 고객이면 중단).
     * 같은 결제KEY 재호출(타임아웃 재시도 등)로 이중 결제되지 않게 토스 orderId 를 결제KEY 로 고정한다
     * (토스는 이미 승인된 orderId 로 다시 결제하면 거절).
     */
    @Override
    public PEAAutoChargeReq.Charge selectAutoChrgTargetInfo(PEAAutoChargeReq.ChargeRanNum reqVO) throws Exception {
        logger.debug("selectAutoChrgTargetInfo start");

        if (reqVO == null || !hasText(reqVO.getStlmKey())) {
            throw new IllegalArgumentException("결제KEY(stlmKey)는 필수입니다.");
        }

        PEAAutoChargeReq.Charge charge = peaAutoChargeDAO.selectAutoChrgTargetInfo(reqVO);
        if (charge == null) {
            logger.warn("자동충전 요청 정보 없음");
            throw new IllegalStateException("자동충전 요청 정보가 없거나 이미 처리된 결제KEY입니다.");
        }

        CustInfoVO custInfo = peaOtcDAO.selectCustInfo(charge.getMcustNo());
        if (custInfo == null) {
            logger.warn("존재하지 않는 고객 - mcustNo: {}", charge.getMcustNo());
            throw new IllegalStateException("존재하지 않는 고객입니다.");
        }
        charge.setCustomerEmail(custInfo.getEmailAddr());
        charge.setCustomerName(custInfo.getCustNm());
        charge.setStlmKey(reqVO.getStlmKey());   // 이후 requestAutoCharge 가 이 키로 난수 테이블에 결과를 갱신
        charge.setOrderId(POS_ORDER_ID_PREFIX + reqVO.getStlmKey());
        charge.setChargeAmtType(AutoChargeAmtType.ROUND_UP_10K);   // POS 는 기존대로 1만 원 단위 올림
        logger.info("자동충전(POS) 대상 조회 - mcustNo: {}, 충전요청금액: {}", charge.getMcustNo(), charge.getChargeAmt());

        logger.debug("selectAutoChrgTargetInfo end");
        return charge;
    }

    /**
     * POS 승인 서버(C)용 자동충전 결제 (서비스 일원화 버전).
     * "결제KEY 조회 → Charge 채우기 → 결제"라는 업무 순서를 서비스가 쥐고, 컨트롤러는 이 메서드 한 번만 호출한다.
     * (기존 /autoChargePos 는 컨트롤러가 selectAutoChrgTargetInfo → requestAutoCharge 를 이어 붙이는 방식으로 그대로 둠.)
     */
    @Override
    public PEAAutoChargeResVO requestAutoChargeWithRandomNum(PEAAutoChargeReq.ChargeRanNum reqVO) throws Exception {
        logger.debug("requestAutoChargeWithRandomNum start");
        PEAAutoChargeResVO resVO = requestAutoCharge(selectAutoChrgTargetInfo(reqVO));
        logger.debug("requestAutoChargeWithRandomNum end");
        return resVO;
    }

    /**
     * 자동충전 결제 이력(AP_CUST_PNT_AUTO_CHRG_HIS) 등록.
     * params 키: mcustNo, tranTypeGbcd(TRAN_TYPE_CHRG/TRAN_TYPE_CHRG_CANCEL), paymentKey, orderId,
     *            realChrgAmt(Integer, 실제 충전/취소 금액. 실패는 0), acntSeq(Integer), bankGbcd, acntNo, bankAcntNm,
     *            procRstGbcd, errMsgCntn, errCd(선택, 없으면 실패 시 "TOSS_FAIL"),
     *            aprvlLedgNo(선택, 나이스 충전/취소 keyMap 에서 받은 승인원장번호. 나이스를 안 탄 건은 null)
     */
    private void insertAutoChrgHis(Map<String, Object> params) {
        String procRstGbcd = (String) params.get("procRstGbcd");
        String acntNo = (String) params.get("acntNo");
        String errMsgCntn = (String) params.get("errMsgCntn");

        PEAPntAutoChrgHisVO hisVO = new PEAPntAutoChrgHisVO();
        hisVO.setMcustNo((String) params.get("mcustNo"));
        hisVO.setTranTypeGbcd((String) params.get("tranTypeGbcd"));
        hisVO.setPaymentKey((String) params.get("paymentKey"));
        hisVO.setOrderId((String) params.get("orderId"));
        hisVO.setChrgTypeGbcd(CHRG_TYPE_AUTO);
        hisVO.setRsvChrgMthdGbcd(RSV_GBCD_NA);
        hisVO.setRsvChrgPrdGbcd(RSV_GBCD_NA);
        hisVO.setRealChrgAmt((Integer) params.get("realChrgAmt"));
        hisVO.setAcntSeq((Integer) params.get("acntSeq"));
        hisVO.setBankGbcd((String) params.get("bankGbcd"));
        // Oracle은 빈 문자열('')을 NULL로 취급하므로 NOT NULL 컬럼엔 플레이스홀더("-")를 사용한다.
        // 계좌번호는 빌링키 발급 시점(issueBillingKey)에 저장되나, 그 이전에 등록된 계좌는 없을 수 있어 방어 처리.
        hisVO.setAcntNo(acntNo == null || acntNo.isEmpty() ? "-" : acntNo);
        hisVO.setBankAcntNm((String) params.get("bankAcntNm"));
        hisVO.setAprvlLedgNo((String) params.get(KEY_APRVL_LEDG_NO));
        hisVO.setProcRstGbcd(procRstGbcd);
        // Oracle은 빈 문자열('')을 NULL로 취급하므로 NOT NULL 컬럼엔 플레이스홀더("-")를 사용한다.
        String errCd = (String) params.get("errCd");
        if (errCd == null) {
            errCd = PROC_RST_FAIL.equals(procRstGbcd) ? "TOSS_FAIL" : "-";
        }
        hisVO.setErrCd(errCd);
        hisVO.setErrMsgCntn(errMsgCntn == null ? "-" : truncateBytes(errMsgCntn, HIS_ERR_MSG_BYTES));
        peaAutoChargeDAO.insertPntAutoChrgHis(hisVO);
    }

    /**
     * NICE 웹소켓 포인트 충전 요청. (전문코드 0105, docs/project/나이스페이-웹소켓-충전전문.md 참고)
     * TODO 회사에서 쓰는 NICE 충전 함수로 본문 교체 예정. 현재는 미구현 스텁.
     *
     * @param keyMap 나이스 응답의 키값을 담아 돌려주는 맵. 승인원장번호는 KEY_APRVL_LEDG_NO("aprvlLedgNo")로 넣는다
     * @return 나이스 충전 승인번호 (null/빈 값=실패)
     */
    String requestNiceCharge(String mcustNo, int chargeAmt, Map<String, Object> keyMap) { // 테스트에서 가로채려고 package-private
        // TODO 회사 NICE 충전 함수로 교체 필요. 실제로는 나이스 충전 승인번호를 돌려주고, 실패면 null/빈 값.
        String now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        keyMap.put(KEY_APRVL_LEDG_NO, "LEDG" + now);
        return "NICESTUB" + now;
    }

    /**
     * 컬럼 크기(BYTE)에 맞게 UTF-8 바이트 기준으로 자른다. 글자 수로 자르면 한글(3바이트)이 컬럼을 넘겨 ORA-12899 가 난다.
     * 글자 중간에서 자르지 않는다. null 은 그대로 null.
     */
    static String truncateBytes(String value, int maxBytes) {
        if (value == null) {
            return null;
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= maxBytes) {
            return value;
        }
        int end = maxBytes;
        while (end > 0 && (bytes[end] & 0xC0) == 0x80) {   // 이어지는 바이트면 글자 시작까지 물러난다
            end--;
        }
        return new String(bytes, 0, end, StandardCharsets.UTF_8);
    }

    /** 토스 시크릿키(환경변수). 테스트에서 바꿔 끼울 수 있게 package-private. */
    String getTossSecretKey() {
        return System.getenv(TOSS_SECRET_KEY_ENV);
    }

    /**
     * [테스트 전용] 빌링 결제에 붙일 TossPayments-Test-Code 값. 붙이지 않을 때는 null.
     * 요청 body 의 tossTestCode 가 있고 시크릿키가 테스트 키(test_sk_…)일 때만 그 값을 돌려준다.
     */
    String resolveTossTestCode(String secretKey, String requestedTestCode) {
        if (!hasText(requestedTestCode)) {
            return null;
        }
        if (secretKey == null || !secretKey.startsWith("test_")) {
            return null;
        }
        return requestedTestCode.trim();
    }

    /**
     * POS 승인 서버(C)용 자동충전 사용취소 (서비스 일원화 버전).
     * C 가 원 충전(10)과 같은 결제KEY 로 사용취소(40) 행을 만들어 호출 → 결제KEY 로 원 충전의 paymentKey/나이스 승인번호 조회 →
     * cancelAutoCharge(토스 취소 → 나이스 취소) → 결과를 사용취소(40) 행에 갱신. 직접 취소 API(autoChargeCancel)는 난수 테이블을 건드리지 않는다.
     */
    @Override
    public PEAAutoChargeResVO cancelAutoChargeWithRandomNum(PEAAutoChargeReq.CancelRanNum reqVO) throws Exception {
        logger.debug("cancelAutoChargeWithRandomNum start");
        PEAAutoChargeResVO resVO = cancelAutoCharge(selectAutoChrgCancelTargetInfo(reqVO));
        logger.debug("cancelAutoChargeWithRandomNum end");
        return resVO;
    }

    /**
     * POS 사용취소 대상 조회 → Cancel 채우기. 결제KEY 만 필수(고객번호는 선택, 있으면 일치 확인).
     * 사용취소(40) 행이 없거나 이미 처리됐거나, 원 충전(10)이 성공 건이 아니면 중단한다.
     * Cancel.stlmKey 가 채워져야 cancelAutoCharge 가 난수 테이블을 갱신한다.
     */
    PEAAutoChargeReq.Cancel selectAutoChrgCancelTargetInfo(PEAAutoChargeReq.CancelRanNum reqVO) {
        if (reqVO == null || !hasText(reqVO.getStlmKey())) {
            throw new IllegalArgumentException("결제KEY(stlmKey)가 없습니다.");
        }
        PEAAutoChargeReq.Cancel cancel = peaAutoChargeDAO.selectAutoChrgCancelTargetInfo(reqVO);
        if (cancel == null) {
            logger.warn("취소 대상 없음 - stlmKey: {}, mcustNo: {}", reqVO.getStlmKey(), reqVO.getMcustNo());
            throw new IllegalStateException("사용취소 요청 정보가 없거나 이미 처리됐거나, 원 충전이 성공 건이 아닙니다.");
        }
        if (!hasText(cancel.getPaymentKey())) {
            throw new IllegalStateException("원 충전의 결제키가 없어 취소할 수 없습니다.");
        }
        cancel.setStlmKey(reqVO.getStlmKey());
        cancel.setCancelReason(hasText(reqVO.getCancelReason()) ? reqVO.getCancelReason() : POS_CANCEL_REASON_DEFAULT);
        cancel.setPayMethod(PayMethod.BILL_AUTO.getCode());   // 자동충전은 항상 빌링
        return cancel;
    }

    /**
     * 자동충전 결제 취소 요청. 포인트 충전 실패 시 토스 결제를 취소한다.
     * 난수 결제KEY(POS) 요청이면(reqVO.stlmKey) 취소 결과를 난수 테이블의 사용취소(40) 행에 남긴다 - 직접 호출은 건드리지 않는다.
     */
    @Override
    public PEAAutoChargeResVO cancelAutoCharge(PEAAutoChargeReq.Cancel reqVO) throws Exception {
        try {
            return processAutoChargeCancel(reqVO);
        } catch (Exception e) {
            updateReqnHisCancelFail(reqVO, e);
            throw e;
        }
    }

    private PEAAutoChargeResVO  processAutoChargeCancel(PEAAutoChargeReq.Cancel reqVO) throws Exception {
        logger.debug("cancelAutoCharge start");

        PayMethod payMethod = PayMethod.of(reqVO.getPayMethod());
        logger.debug("cancelAutoCharge payMethod: {}", payMethod);

        if (reqVO.getPaymentKey() == null || reqVO.getPaymentKey().isEmpty()) {
            throw new IllegalArgumentException("취소할 결제의 paymentKey가 없습니다.");
        }

        PEAPntAutoChrgHisVO originalHis =
                peaAutoChargeDAO.selectPntAutoChrgHisByPaymentKey(reqVO.getMcustNo(), reqVO.getPaymentKey());
        if (originalHis == null) {
            logger.warn("본인 결제가 아닌 paymentKey 취소 시도 - mcustNo: {}, paymentKey: {}",
                    reqVO.getMcustNo(), reqVO.getPaymentKey());
            throw new IllegalStateException("본인 결제가 아니거나 존재하지 않는 결제입니다.");
        }

        Map<String, Object> hisParams = new HashMap<>();
        hisParams.put("mcustNo", reqVO.getMcustNo());
        hisParams.put("tranTypeGbcd", TRAN_TYPE_CHRG_CANCEL);
        hisParams.put("paymentKey", reqVO.getPaymentKey());
        hisParams.put("orderId", originalHis.getOrderId());
        hisParams.put("realChrgAmt", 0);

        hisParams.put("acntSeq", originalHis.getAcntSeq());
        hisParams.put("bankGbcd", originalHis.getBankGbcd());
        hisParams.put("acntNo", originalHis.getAcntNo());
        hisParams.put("bankAcntNm", originalHis.getBankAcntNm());

        JSONObject tossCancel;
        try {
            tossCancel = requestTossPaymentCancel(reqVO.getPaymentKey(), reqVO.getCancelReason());
        } catch (Exception e) {
            hisParams.put("procRstGbcd", PROC_RST_FAIL);
            hisParams.put("errMsgCntn", e.getMessage());
            insertAutoChrgHis(hisParams);
            throw e;
        }

        // 취소 성공 건은 취소된 금액(원본 실충전금액)을 REAL_CHRG_AMT 에 남긴다 (충전/취소 구분은 TRAN_TYPE_GBCD=20)
        int cancelAmt = originalHis.getRealChrgAmt() == null ? 0 : originalHis.getRealChrgAmt();

        // 토스 취소 직후 취소 건의 transactionKey 를 난수 테이블에 먼저 남긴다 - 나이스 단계에서 장애가 나도 토스 취소를 추적할 수 있게
        // (토스는 취소해도 paymentKey 를 새로 주지 않고 취소 건마다 transactionKey 를 준다)
        String tossTransactionKey = extractTossCancelTransactionKey(tossCancel);
        updateReqnHisCancelToss(reqVO, tossTransactionKey);

        // 나이스 충전 승인번호가 있는 요청(POS)만 토스 취소 다음에 나이스 충전 취소를 호출한다.
        // 직접 취소 API 는 승인번호를 안 주므로(보상 처리: 나이스 충전 자체가 실패한 건) 토스 취소만 한다.
        String niceCancelAprvlNo = null;
        if (hasText(reqVO.getAlcoChrgAprvlNo())) {
            String niceErr = null;
            Map<String, Object> keyMap = new HashMap<>();   // 나이스 취소 응답 키(취소 건의 승인원장번호). 취소 이력 저장 때 같이 남긴다
            try {
                niceCancelAprvlNo = requestNiceCancel(reqVO.getMcustNo(), reqVO.getAlcoChrgAprvlNo(), cancelAmt, keyMap);
            } catch (Exception niceEx) {
                logger.error("NICE 충전 취소 호출 오류 - mcustNo: {}, alcoChrgAprvlNo: {}", reqVO.getMcustNo(), reqVO.getAlcoChrgAprvlNo(), niceEx);
                niceErr = niceEx.getMessage();
            }
            hisParams.put(KEY_APRVL_LEDG_NO, keyMap.get(KEY_APRVL_LEDG_NO));
            if (!hasText(niceCancelAprvlNo)) {
                // 토스는 이미 취소됐는데 나이스 취소가 실패한 상태 - 대사/수작업 확인이 필요하므로 메시지에 분명히 남긴다.
                String errMsg = "토스 결제 취소 완료 후 NICE 포인트 충전 취소 실패" + (hasText(niceErr) ? ": " + niceErr : "");
                logger.error("{} - mcustNo: {}, paymentKey: {}, cancelTransactionKey: {}, alcoChrgAprvlNo: {}",
                        errMsg, reqVO.getMcustNo(), reqVO.getPaymentKey(), tossTransactionKey, reqVO.getAlcoChrgAprvlNo());
                hisParams.put("procRstGbcd", PROC_RST_FAIL);
                hisParams.put("errCd", "NICE_CANCEL_FAIL");
                hisParams.put("errMsgCntn", errMsg);
                insertAutoChrgHis(hisParams);
                throw new AutoChargeException("NICE_CANCEL_FAIL", errMsg);
            }
        }

        hisParams.put("realChrgAmt", cancelAmt);
        hisParams.put("procRstGbcd", PROC_RST_SUCCESS);
        insertAutoChrgHis(hisParams);
        updateReqnHisCancelFinal(reqVO, niceCancelAprvlNo, cancelAmt);

        PEAAutoChargeResVO resVO = new PEAAutoChargeResVO();
        resVO.setMcustNo(reqVO.getMcustNo());
        resVO.setPaymentKey(reqVO.getPaymentKey());
        resVO.setStatus((String) tossCancel.get("status"));
        resVO.setMessage("자동충전 결제 취소 완료");

        logger.debug("cancelAutoCharge end");
        return resVO;
    }

    /** 토스 취소 응답(cancels 배열)의 마지막 취소 건 transactionKey. 없으면 null. */
    private String extractTossCancelTransactionKey(JSONObject tossCancel) {
        Object cancels = tossCancel.get("cancels");
        if (cancels instanceof JSONArray && !((JSONArray) cancels).isEmpty()) {
            JSONArray arr = (JSONArray) cancels;
            Object last = arr.get(arr.size() - 1);
            if (last instanceof Map) {
                Object txKey = ((Map<?, ?>) last).get("transactionKey");
                if (txKey != null) {
                    return txKey.toString();
                }
            }
        }
        logger.warn("토스 취소 응답에 transactionKey 가 없음 - paymentKey: {}", tossCancel.get("paymentKey"));
        return null;
    }

    /**
     * NICE 웹소켓 포인트 충전 취소 요청.
     * TODO 회사에서 쓰는 NICE 충전 취소 함수로 본문 교체 예정. 현재는 미구현 스텁 (requestNiceCharge 와 같은 방식).
     *
     * @param keyMap 나이스 응답의 키값을 담아 돌려주는 맵. 취소 건의 승인원장번호는 KEY_APRVL_LEDG_NO("aprvlLedgNo")로 넣는다
     * @return 나이스 취소 승인번호 (null/빈 값=실패)
     */
    String requestNiceCancel(String mcustNo, String alcoChrgAprvlNo, int cancelAmt, Map<String, Object> keyMap) { // 테스트에서 가로채려고 package-private
        // TODO 회사 NICE 충전 취소 함수로 교체 필요. 실제로는 나이스 취소 승인번호를 돌려주고, 실패면 null/빈 값 (또는 예외).
        String now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        keyMap.put(KEY_APRVL_LEDG_NO, "LCNL" + now);
        return "NICECANCEL" + now;
    }

    // ===== 난수 결제KEY 테이블 사용취소(40) 행 결과 갱신 - 직접 취소 API(stlmKey 없음)는 아무것도 하지 않는다 =====

    /** 토스 취소 직후: 취소 건의 transactionKey 만 먼저 저장(ID 라 자르지 않는다). */
    private void updateReqnHisCancelToss(PEAAutoChargeReq.Cancel reqVO, String tossTransactionKey) {
        PEAAutoChrgReqnHisVO vo = newReqnHisVO(reqVO.getStlmKey(), reqVO.getMcustNo(), TRAN_TYPE_USE_CANCEL);
        if (vo == null || !hasText(tossTransactionKey)) {
            return;
        }
        vo.setAlcoTranId(tossTransactionKey);
        updateAutoChrgReqnHis(vo, "토스 취소키 저장");
    }

    /** 최종 성공: 나이스 취소 승인번호(있을 때) + 취소금액 + 응답코드 0000 + 응답메시지. */
    private void updateReqnHisCancelFinal(PEAAutoChargeReq.Cancel reqVO, String niceCancelAprvlNo, int cancelAmt) {
        PEAAutoChrgReqnHisVO vo = newReqnHisVO(reqVO.getStlmKey(), reqVO.getMcustNo(), TRAN_TYPE_USE_CANCEL);
        if (vo == null) {
            return;
        }
        vo.setAlcoChrgAprvlNo(niceCancelAprvlNo);
        vo.setRealChrgAmt(cancelAmt);
        vo.setRespCd(RESP_CD_SUCCESS);
        vo.setRespMsg("자동충전 사용취소 완료");
        updateAutoChrgReqnHis(vo, "취소 최종 성공 저장");
    }

    /** 최종 실패: 응답코드는 던진 예외의 코드(AutoChargeException.errCd), 없으면 9999. */
    private void updateReqnHisCancelFail(PEAAutoChargeReq.Cancel reqVO, Exception e) {
        if (reqVO == null) {
            return;
        }
        PEAAutoChrgReqnHisVO vo = newReqnHisVO(reqVO.getStlmKey(), reqVO.getMcustNo(), TRAN_TYPE_USE_CANCEL);
        if (vo == null) {
            return;
        }
        String errCd = e instanceof AutoChargeException ? ((AutoChargeException) e).getErrCd() : null;
        vo.setRespCd(truncateBytes(hasText(errCd) ? errCd : RESP_CD_FAIL_DEFAULT, REQN_RESP_CD_BYTES));
        vo.setRespMsg(truncateBytes(e.getMessage(), REQN_RESP_MSG_BYTES));
        updateAutoChrgReqnHis(vo, "취소 최종 실패 저장");
    }

    /** 자동충전 설정 조회. */
    @Override
    public PEAAutoChrgReqDtlVO getAutoChrgSetting(PEAAutoChargeReq.AutoChrgInquiry reqVO) throws Exception {
        logger.debug("getAutoChrgSetting start");
        return peaAutoChargeDAO.selectAutoChrgReqDtl(reqVO.getMcustNo());
    }

    /** 자동충전 설정. 등록 이력이 없으면 신규 등록, 있으면 AUTO_CHRG_YN=Y로 갱신. */
    @Override
    public PEAAutoChrgReqDtlVO setAutoCharge(PEAAutoChargeReq.AutoChrgSet reqVO, HttpServletRequest request) throws Exception {
        logger.debug("setAutoCharge start");

        if (reqVO.getPty1AcntSeq() == null) {
            throw new IllegalStateException("1순위 계좌를 선택해야 합니다.");
        }
        validateAcntRegistered(reqVO.getMcustNo(), reqVO.getPty1AcntSeq());
        if (reqVO.getPty2AcntSeq() != null) {
            validateAcntRegistered(reqVO.getMcustNo(), reqVO.getPty2AcntSeq());
        }

        PEAAutoChrgReqDtlVO existing = peaAutoChargeDAO.selectAutoChrgReqDtl(reqVO.getMcustNo());

        PEAAutoChrgReqDtlVO reqDtlVO = new PEAAutoChrgReqDtlVO();


        reqDtlVO.setMcustNo(reqVO.getMcustNo());
        reqDtlVO.setAutoChrgYn("Y");
        reqDtlVO.setPty1AcntSeq(reqVO.getPty1AcntSeq());
        reqDtlVO.setPty2AcntSeq(reqVO.getPty2AcntSeq());
        // 임시 확인 TODO 세션 로그인 정보(등록자ID)로 교체 필요. 현재는 임시값.
        reqDtlVO.setChgpId(reqVO.getMcustNo());
        reqDtlVO.setChgpIp(request.getRemoteAddr());

        if (existing == null) {
            reqDtlVO.setRgstId(reqVO.getMcustNo());
            reqDtlVO.setRgstIp(request.getRemoteAddr());
            peaAutoChargeDAO.insertAutoChrgReqDtl(reqDtlVO);
        } else {
            peaAutoChargeDAO.updateAutoChrgReqDtl(reqDtlVO);
        }

        logger.debug("setAutoCharge end");
        return peaAutoChargeDAO.selectAutoChrgReqDtl(reqVO.getMcustNo());
    }

    /** 자동충전 설정 해제. AUTO_CHRG_YN=N으로 갱신 (1/2순위 계좌는 유지). */
    @Override
    public PEAAutoChrgReqDtlVO unsetAutoCharge(PEAAutoChargeReq.AutoChrgUnset reqVO, HttpServletRequest request) throws Exception {
        logger.debug("unsetAutoCharge start");

        PEAAutoChrgReqDtlVO existing = peaAutoChargeDAO.selectAutoChrgReqDtl(reqVO.getMcustNo());
        if (existing == null) {
            throw new IllegalStateException("등록된 자동충전 설정이 없습니다.");
        }

        existing.setAutoChrgYn("N");
        // 임시 확인 TODO 세션 로그인 정보(등록자ID)로 교체 필요. 현재는 임시값.
        existing.setChgpId(reqVO.getMcustNo());
        existing.setChgpIp(request.getRemoteAddr());
        peaAutoChargeDAO.updateAutoChrgReqDtl(existing);

        logger.debug("unsetAutoCharge end");
        return peaAutoChargeDAO.selectAutoChrgReqDtl(reqVO.getMcustNo());
    }

    /** 예약충전 목록 조회. */
    @Override
    public List<PEARsvChrgReqDtlVO> getRsvChrgList(PEAAutoChargeReq.RsvChrgInquiry reqVO) throws Exception {
        logger.debug("getRsvChrgList start");
        List<PEARsvChrgReqDtlVO> rsvChrgList = peaAutoChargeDAO.selectRsvChrgReqDtlList(reqVO.getMcustNo());

        // "충전 일정" 표시문구 / "다음 충전 일정"은 DB 컬럼이 아니라 조회 시점 기준으로 매번 계산
        LocalDate today = LocalDate.now();
        for (PEARsvChrgReqDtlVO rsvChrg : rsvChrgList) {
            rsvChrg.setRsvChrgScheduleNm(buildRsvChrgScheduleNm(rsvChrg));
            LocalDate nextChrgDate = calculateNextChrgDate(rsvChrg, today);
            rsvChrg.setNextChrgDtm(nextChrgDate == null ? null : nextChrgDate.format(YYYYMMDD_FORMATTER));
        }

        logger.debug("getRsvChrgList end - size: {}", rsvChrgList.size());
        return rsvChrgList;
    }

    /**
     * 화면 표시용 "충전 일정" 문구 조합. 예: "매주 월요일 오전 00시", "매월 15일 오전 00시".
     * 매주는 요일(RSV_CHRG_DLU_GBCD), 매월은 충전일(RSV_CHRG_DLU)을 쓴다 (2026-10-07 규칙).
     * "오전 00시"는 예약충전 공통 고정 실행시각(사용가이드 안내문구 기준)이라 DB값이 아니라 상수로 붙인다.
     */
    private String buildRsvChrgScheduleNm(PEARsvChrgReqDtlVO rsvChrg) {
        String pridNm = rsvChrg.getRsvChrgPridNm() != null ? rsvChrg.getRsvChrgPridNm() : "";
        String dluPart;
        if (RSV_CHRG_PRID_MONTHLY.equals(rsvChrg.getRsvChrgPridGbcd())) {
            dluPart = hasText(rsvChrg.getRsvChrgDlu()) ? rsvChrg.getRsvChrgDlu() + "일" : "";
        } else {
            // 01~07(요일)은 CM_CD_MST.CD_NM이 "월"/"화"처럼 요일 한 글자만 있어서 "요일"을 붙인다.
            dluPart = rsvChrg.getRsvChrgDluGbcdNm() != null ? rsvChrg.getRsvChrgDluGbcdNm() : "";
            if (!dluPart.isEmpty()) {
                dluPart = dluPart + "요일";
            }
        }
        return (pridNm + " " + dluPart + " 오전 00시").trim();
    }

    /**
     * 다음 충전 실행일을 계산한다. "다음"이므로 오늘 날짜는 포함하지 않고 항상 오늘보다 뒤의 날짜를 반환한다.
     * TODO 미확인: "오늘이 마침 지정일인 경우"의 실제 정책(오늘 처리 후 다음달/다음주로 넘어가는지)은
     *              등록/변경 화면이나 배치 실행 로직 확인 전까지 "오늘은 이미 지난 것으로 보고 다음 주기로 계산"으로 가정.
     * postJson()과 동일한 이유로 package-private: 단위테스트(PEAAutoChargeServiceImplTest)에서 직접 호출해서 검증하기 위함.
     */
    LocalDate calculateNextChrgDate(PEARsvChrgReqDtlVO rsvChrg, LocalDate today) {
        String pridGbcd = rsvChrg.getRsvChrgPridGbcd();
        if (pridGbcd == null) {
            return null;
        }

        if (RSV_CHRG_PRID_WEEKLY.equals(pridGbcd)) {
            // "매주"인데 dluGbcd가 요일코드(01~07)가 아니면(예: 08, 09가 잘못 들어온 경우)
            // DayOfWeek.of()가 DateTimeException을 던져서 조회 전체가 죽으므로, 요일코드일 때만 진입.
            String dluGbcd = rsvChrg.getRsvChrgDluGbcd();
            Integer isoDayOfWeek = parseWeekdayGbcd(dluGbcd);
            if (isoDayOfWeek == null) {
                logger.warn("매주 주기인데 요일코드가 아닌 dluGbcd - mcustNo: {}, reqSeq: {}, dluGbcd: {}",
                        rsvChrg.getMcustNo(), rsvChrg.getReqSeq(), dluGbcd);
                return null;
            }
            DayOfWeek targetDayOfWeek = DayOfWeek.of(isoDayOfWeek);
            return today.with(TemporalAdjusters.next(targetDayOfWeek));
        }

        if (RSV_CHRG_PRID_MONTHLY.equals(pridGbcd)) {
            // 매월은 충전일(RSV_CHRG_DLU, 1~31)만 쓴다. 일구분(DLU_GBCD)은 안 쓰는 값 (2026-10-07 규칙).
            // 그 달에 없는 날(예: 31일인데 4월)은 그 달 말일로 당겨서 계산 - 배치 selectRsvChrgTargetBySchedule 과 같은 규칙.
            Integer targetDay = parseChargeDay(rsvChrg.getRsvChrgDlu());
            if (targetDay == null || targetDay < 1 || targetDay > 31) {
                logger.warn("매월 주기인데 rsvChrgDlu 값이 1~31이 아님 - mcustNo: {}, reqSeq: {}, rsvChrgDlu: {}",
                        rsvChrg.getMcustNo(), rsvChrg.getReqSeq(), rsvChrg.getRsvChrgDlu());
                return null;
            }
            LocalDate thisMonthTarget = clampToMonth(YearMonth.from(today), targetDay);
            if (thisMonthTarget.isAfter(today)) {
                return thisMonthTarget;
            }
            return clampToMonth(YearMonth.from(today).plusMonths(1), targetDay);
        }

        return null;
    }

    /**
     * dluGbcd(01~07)를 ISO DayOfWeek 값(1=월~7=일)으로 변환한다. 범위를 벗어나거나 숫자가 아니면 null.
     * CM_CD_MST 실조회 결과(2026-09) 01=일,02=월,03=화,04=수,05=목,06=금,07=토 로 확인됨 - 일요일부터 시작하는 순서라
     * ISO(1=월~7=일)와 그대로 안 맞고 변환이 필요함. cd=1(일)만 ISO 7로, 나머지는 cd-1로 매핑.
     */
    private Integer parseWeekdayGbcd(String dluGbcd) {
        if (dluGbcd == null) {
            return null;
        }
        try {
            int cd = Integer.parseInt(dluGbcd);
            if (cd < 1 || cd > 7) {
                return null;
            }
            return (cd == 1) ? 7 : (cd - 1);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** rsvChrgDlu(직접입력 일자)를 정수로 파싱한다. null이거나 숫자가 아니면 null을 반환한다(예외를 던지지 않음). */
    private Integer parseChargeDay(String rsvChrgDlu) {
        if (rsvChrgDlu == null) {
            return null;
        }
        try {
            return Integer.parseInt(rsvChrgDlu);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 대상 일자가 그 달의 마지막 날보다 크면 그 달의 마지막 날로 당겨준다.
     * 예) 31일 → 2월 평년 28일 / 윤년 29일, 4월 30일.
     */
    private LocalDate clampToMonth(YearMonth yearMonth, int day) {
        int clampedDay = Math.min(day, yearMonth.lengthOfMonth());
        return yearMonth.atDay(clampedDay);
    }

    /**
     * 예약충전 등록/수정 요청값 검증. 규칙에 안 맞으면 예외를 던진다 (2026-10-07).
     * 잘못된 값이 조용히 저장되면 배치에서 대상이 안 돼 "예약은 됐는데 결제가 안 되는" 상태가 되므로
     * 등록 시점에 호출하는 쪽에서 바로 알 수 있게 막는다. 중복 체크(selectRsvChrgDupCnt) 전에 호출한다.
     *
     * - 공통   : 충전방법 01(금액부족)/02(지정일)만, 충전금액(rsvChrgAmt) 0보다 커야 함
     * - 금액부족: 예약기준금액구분(rsvBsicAmtGbcd) 필수 + 예약기준금액(rsvBsicAmt) 0보다 커야 함. 주기/요일/충전일은 쓰지 않으므로 입력 불가
     * - 지정일 : 주기 01(매주)/02(매월)만
     *     매주 → 요일(rsvChrgDluGbcd) 01~07 필수, 충전일(rsvChrgDlu) 입력 불가
     *     매월 → 충전일(rsvChrgDlu) 1~31 필수, 요일(rsvChrgDluGbcd) 입력 불가
     *            (그 달에 없는 날은 배치에서 말일로 당겨 실행. 08 말일/09 직접입력 코드는 폐지)
     */
    void validateRsvChrgReq(PEAAutoChargeReq.RsvChrgSet reqVO) { // 테스트에서 직접 호출하려고 package-private
        String mthdGbcd = reqVO.getRsvChrgMthdGbcd();
        String pridGbcd = reqVO.getRsvChrgPridGbcd();
        String dluGbcd = reqVO.getRsvChrgDluGbcd();
        String dlu = reqVO.getRsvChrgDlu();

        if (!RSV_CHRG_MTHD_BAL.equals(mthdGbcd) && !RSV_CHRG_MTHD_SCHD.equals(mthdGbcd)) {
            throw new IllegalStateException("예약충전방법(rsvChrgMthdGbcd)은 01(금액부족) 또는 02(지정일)만 가능합니다.");
        }
        if (reqVO.getRsvChrgAmt() == null || reqVO.getRsvChrgAmt() <= 0) {
            throw new IllegalStateException("충전금액(rsvChrgAmt)은 0보다 커야 합니다.");
        }

        if (RSV_CHRG_MTHD_BAL.equals(mthdGbcd)) {
            if (!hasText(reqVO.getRsvBsicAmtGbcd())) {
                throw new IllegalStateException("금액부족 예약충전은 예약기준금액구분(rsvBsicAmtGbcd)을 입력해야 합니다.");
            }
            if (reqVO.getRsvBsicAmt() == null || reqVO.getRsvBsicAmt() <= 0) {
                throw new IllegalStateException("금액부족 예약충전은 예약기준금액(rsvBsicAmt)을 0보다 크게 입력해야 합니다.");
            }
            if (hasText(pridGbcd) || hasText(dluGbcd) || hasText(dlu)) {
                throw new IllegalStateException("금액부족 예약충전은 주기/요일/충전일(rsvChrgPridGbcd/rsvChrgDluGbcd/rsvChrgDlu)을 입력할 수 없습니다.");
            }
            return;
        }

        if (RSV_CHRG_PRID_WEEKLY.equals(pridGbcd)) {
            if (hasText(dlu)) {
                throw new IllegalStateException("매주 예약충전은 예약충전일(rsvChrgDlu)을 입력할 수 없습니다. 요일(rsvChrgDluGbcd)만 입력해주세요.");
            }
            if (dluGbcd == null || !dluGbcd.matches("0[1-7]")) {
                throw new IllegalStateException("매주 예약충전은 요일(rsvChrgDluGbcd)을 01(일)~07(토)로 입력해야 합니다.");
            }
        } else if (RSV_CHRG_PRID_MONTHLY.equals(pridGbcd)) {
            if (hasText(dluGbcd)) {
                throw new IllegalStateException("매월 예약충전은 예약충전일구분(rsvChrgDluGbcd)을 입력할 수 없습니다. 예약충전일(rsvChrgDlu)만 입력해주세요.");
            }
            Integer day = parseChargeDay(dlu);
            if (day == null || day < 1 || day > 31) {
                throw new IllegalStateException("매월 예약충전은 예약충전일(rsvChrgDlu)을 1~31 사이 숫자로 입력해야 합니다.");
            }
        } else {
            throw new IllegalStateException("지정일 예약충전은 주기(rsvChrgPridGbcd)를 01(매주) 또는 02(매월)로 입력해야 합니다.");
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    /**
     * 동일 스케줄이 이미 등록돼있는지 확인한다. 있으면 예외를 던진다 (매주=요일, 매월=충전일, 금액부족=기준금액구분이 같을 때).
     * 계좌/충전금액은 판정 기준에서 뺐다 - "언제 실행되는지"가 같으면 계좌·충전금액이 달라도 중복이라서.
     *
     * @param reqSeq 수정(UPDATE) 모드일 때만 값이 있음 - 자기 자신은 중복 대상에서 제외해야 하므로 넘긴다.
     */
    private void validateRsvChrgDup(PEAAutoChargeReq.RsvChrgSet reqVO, Integer reqSeq) throws Exception {
        PEARsvChrgReqDtlVO dupCheckVO = new PEARsvChrgReqDtlVO();
        dupCheckVO.setMcustNo(reqVO.getMcustNo());
        dupCheckVO.setRsvChrgMthdGbcd(reqVO.getRsvChrgMthdGbcd());
        dupCheckVO.setRsvChrgPridGbcd(reqVO.getRsvChrgPridGbcd());
        dupCheckVO.setRsvChrgDluGbcd(reqVO.getRsvChrgDluGbcd());
        dupCheckVO.setRsvChrgDlu(reqVO.getRsvChrgDlu());
        dupCheckVO.setRsvBsicAmtGbcd(reqVO.getRsvBsicAmtGbcd());
        dupCheckVO.setReqSeq(reqSeq);

        int dupCnt = peaAutoChargeDAO.selectRsvChrgDupCnt(dupCheckVO);
        if (dupCnt > 0) {
            logger.warn("동일 스케줄의 예약충전이 이미 등록돼있음 - mcustNo: {}, rsvChrgMthdGbcd: {}, rsvChrgPridGbcd: {}, rsvChrgDluGbcd: {}, rsvChrgDlu: {}",
                    reqVO.getMcustNo(), reqVO.getRsvChrgMthdGbcd(), reqVO.getRsvChrgPridGbcd(), reqVO.getRsvChrgDluGbcd(), reqVO.getRsvChrgDlu());
            throw new IllegalStateException("동일한 조건의 예약충전이 이미 등록되어 있습니다.");
        }
    }

    /** 예약충전 설정. reqSeq 미입력 시 신규 등록(채번), 입력 시 해당 건 수정. */
    @Override
    public List<PEARsvChrgReqDtlVO> setRsvCharge(PEAAutoChargeReq.RsvChrgSet reqVO, HttpServletRequest request) throws Exception {
        logger.debug("setRsvCharge start");

        if (reqVO.getPty1AcntSeq() == null) {
            throw new IllegalStateException("1순위 계좌를 선택해야 합니다.");
        }
        validateAcntRegistered(reqVO.getMcustNo(), reqVO.getPty1AcntSeq());
        if (reqVO.getPty2AcntSeq() != null) {
            validateAcntRegistered(reqVO.getMcustNo(), reqVO.getPty2AcntSeq());
        }
        validateRsvChrgReq(reqVO);
        if (RSV_CHRG_MTHD_SCHD.equals(reqVO.getRsvChrgMthdGbcd()) && RSV_CHRG_PRID_MONTHLY.equals(reqVO.getRsvChrgPridGbcd())) {
            // '05', '+5' 같은 표기 차이로 중복 비교(문자열 =)가 빗나가지 않게 저장 전에 '5' 형태로 통일
            reqVO.setRsvChrgDlu(String.valueOf(parseChargeDay(reqVO.getRsvChrgDlu())));
        }
        validateRsvChrgDup(reqVO, reqVO.getReqSeq());

        PEARsvChrgReqDtlVO rsvVO = new PEARsvChrgReqDtlVO();
        rsvVO.setMcustNo(reqVO.getMcustNo());
        rsvVO.setPty1AcntSeq(reqVO.getPty1AcntSeq());
        rsvVO.setPty2AcntSeq(reqVO.getPty2AcntSeq());

        rsvVO.setRsvChrgMthdGbcd(reqVO.getRsvChrgMthdGbcd());
        rsvVO.setRsvChrgPridGbcd(reqVO.getRsvChrgPridGbcd());
        rsvVO.setRsvChrgDluGbcd(reqVO.getRsvChrgDluGbcd());
        rsvVO.setRsvChrgDlu(reqVO.getRsvChrgDlu());

        rsvVO.setRsvBsicAmtGbcd(reqVO.getRsvBsicAmtGbcd());
        rsvVO.setRsvBsicAmt(reqVO.getRsvBsicAmt());
        rsvVO.setRsvChrgAmt(reqVO.getRsvChrgAmt());
        // 임시 확인 TODO 세션 로그인 정보(등록자ID)로 교체 필요. 현재는 임시값.
        rsvVO.setChgpId(reqVO.getMcustNo());
        rsvVO.setChgpIp(request.getRemoteAddr());

        if (reqVO.getReqSeq() == null) {
            Map<String, Object> maxReqSeqMap = peaAutoChargeDAO.selectMaxRsvChrgReqSeq(reqVO.getMcustNo());
            Number maxReqSeq = maxReqSeqMap == null ? null : (Number) maxReqSeqMap.get("REQ_SEQ");
            int reqSeq = maxReqSeq == null ? 1 : maxReqSeq.intValue() + 1;

            rsvVO.setReqSeq(reqSeq);
            rsvVO.setRgstId(reqVO.getMcustNo());
            rsvVO.setRgstIp(request.getRemoteAddr());
            peaAutoChargeDAO.insertRsvChrgReqDtl(rsvVO);
        } else {
            rsvVO.setReqSeq(reqVO.getReqSeq());
            int updatedCount = peaAutoChargeDAO.updateRsvChrgReqDtl(rsvVO);
            if (updatedCount == 0) {
                logger.warn("수정할 예약충전 건 없음 - mcustNo: {}, reqSeq: {}", reqVO.getMcustNo(), reqVO.getReqSeq());
                throw new IllegalStateException("해당 예약충전 신청 내역이 존재하지 않습니다.");
            }
        }

        logger.debug("setRsvCharge end");
        return peaAutoChargeDAO.selectRsvChrgReqDtlList(reqVO.getMcustNo());
    }

    /** 예약충전 설정 해제. 기존 값을 그대로 불러와 DEL_YN만 'Y'로 바꿔서 공용 update로 처리한다. */
    @Override
    public List<PEARsvChrgReqDtlVO> unsetRsvCharge(PEAAutoChargeReq.RsvChrgUnset reqVO, HttpServletRequest request) throws Exception {
        logger.debug("unsetRsvCharge start");

        List<PEARsvChrgReqDtlVO> currentList = peaAutoChargeDAO.selectRsvChrgReqDtlList(reqVO.getMcustNo());
        PEARsvChrgReqDtlVO existing = currentList.stream()
                .filter(vo -> reqVO.getReqSeq().equals(vo.getReqSeq()))
                .findFirst()
                .orElse(null);
        if (existing == null) {
            logger.warn("해제할 예약충전 건 없음 - mcustNo: {}, reqSeq: {}", reqVO.getMcustNo(), reqVO.getReqSeq());
            throw new IllegalStateException("해당 예약충전 신청 내역이 존재하지 않습니다.");
        }

        existing.setDelYn("Y");
        existing.setDelDtm(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss")));
        // 임시 확인 TODO 세션 로그인 정보(등록자ID)로 교체 필요. 현재는 임시값.
        existing.setChgpId(reqVO.getMcustNo());
        existing.setChgpIp(request.getRemoteAddr());
        peaAutoChargeDAO.updateRsvChrgReqDtl(existing);

        logger.debug("unsetRsvCharge end");
        return peaAutoChargeDAO.selectRsvChrgReqDtlList(reqVO.getMcustNo());
    }

    /** 포인트 사용 우선순위 선택지 + 고객의 현재 선택 여부 조회. */
    @Override
    public List<PEAPntPriorityVO> getPntPriorityList(PEAAutoChargeReq.PntPriorityInquiry reqVO) throws Exception {
        logger.debug("getPntPriorityList start");
        List<PEAPntPriorityVO> priorityList = peaAutoChargeDAO.selectPntPriorityList(reqVO.getMcustNo());
        logger.debug("getPntPriorityList end - size: {}", priorityList.size());
        return priorityList;
    }

    /** 포인트 사용 우선순위 설정. 값이 실제로 바뀐 경우에만 갱신 + 변경이력을 남긴다. */
    @Override
    public List<PEAPntPriorityVO> setPntPriority(PEAAutoChargeReq.PntPrioritySet reqVO, HttpServletRequest request) throws Exception {
        logger.debug("setPntPriority start");

        String currentPntTypeGbcd = peaAutoChargeDAO.selectCustPntTypeGbcd(reqVO.getMcustNo());
        if (reqVO.getPntTypeGbcd().equals(currentPntTypeGbcd)) {
            logger.info("포인트 우선순위 변경 없음(동일 값) - mcustNo: {}, pntTypeGbcd: {}", reqVO.getMcustNo(), reqVO.getPntTypeGbcd());
            return peaAutoChargeDAO.selectPntPriorityList(reqVO.getMcustNo());
        }

        PEAPntInfVO pntInfVO = new PEAPntInfVO();
        pntInfVO.setMcustNo(reqVO.getMcustNo());
        pntInfVO.setPntTypeGbcd(reqVO.getPntTypeGbcd());
        // 임시 확인 TODO 세션 로그인 정보(등록자ID)로 교체 필요. 현재는 임시값.
        pntInfVO.setChgpId(reqVO.getMcustNo());
        pntInfVO.setChgpIp(request.getRemoteAddr());

        int updatedCount = peaAutoChargeDAO.updatePntInfPntType(pntInfVO);
        if (updatedCount == 0) {
            logger.warn("포인트 현황 정보 없는 고객의 우선순위 설정 시도 - mcustNo: {}", reqVO.getMcustNo());
            throw new IllegalStateException("포인트 현황 정보가 없는 고객입니다.");
        }

        PEAPntPrtyChgHisVO hisVO = new PEAPntPrtyChgHisVO();
        hisVO.setMcustNo(reqVO.getMcustNo());
        hisVO.setPntTypeGbcd(reqVO.getPntTypeGbcd());
        hisVO.setRgstId(reqVO.getMcustNo());
        hisVO.setRgstIp(request.getRemoteAddr());
        hisVO.setChgpId(reqVO.getMcustNo());
        hisVO.setChgpIp(request.getRemoteAddr());
        peaAutoChargeDAO.insertPntPrtyChgHis(hisVO);

        logger.info("포인트 우선순위 변경 완료 - mcustNo: {}, pntTypeGbcd: {}", reqVO.getMcustNo(), reqVO.getPntTypeGbcd());

        logger.debug("setPntPriority end");
        return peaAutoChargeDAO.selectPntPriorityList(reqVO.getMcustNo());
    }

    /**
     * 고객별 등록계좌 목록 조회. 계좌별 autoChrgUseYn / rsvChrgUseYn / deletableYn 는 쿼리에서 계산해서 내려온다.
     * 목록 구분(rsvChrgYn): Y=예약충전 계좌목록(등록된 순), N/미입력=자동충전 계좌목록(자동충전 1순위, 2순위 먼저, 나머지는 등록된 순).
     */
    @Override
    public List<PEAAutoChargeVO> getChrgAcntList(PEAAutoChargeReq.ChrgAcntInquiry reqVO) throws Exception {
        logger.debug("getChrgAcntList start");

        PEAAutoChargeVO filter = new PEAAutoChargeVO();
        filter.setMcustNo(reqVO.getMcustNo());
        filter.setRsvChrgYn(reqVO.getRsvChrgYn());

        List<PEAAutoChargeVO> acntList = peaAutoChargeDAO.selectChrgAcntList(filter);
        logger.debug("getChrgAcntList end - size: {}", acntList.size());
        return acntList;
    }

    /**
     * 충전계좌 삭제. row를 지우지 않고 DEL_YN='Y'로 표시하는 논리 삭제다.
     * 자동충전(AUTO_CHRG_YN='Y') 또는 예약충전(삭제되지 않은 건)에 1/2순위로 걸려 있는 계좌는 삭제를 거부한다.
     * (사용여부 판단은 selectChrgAcntList 가 계산해 내려주는 autoChrgUseYn / rsvChrgUseYn 를 그대로 사용)
     * 삭제 후 갱신된 계좌 목록을 반환한다. (다른 unset* API 와 동일 패턴)
     */
    @Override
    public List<PEAAutoChargeVO> deleteChrgAcnt(PEAAutoChargeReq.ChrgAcntDelete reqVO) throws Exception {
        logger.debug("deleteChrgAcnt start - mcustNo: {}, acntSeq: {}", reqVO.getMcustNo(), reqVO.getAcntSeq());

        if (reqVO.getMcustNo() == null || reqVO.getMcustNo().isEmpty()) {
            throw new IllegalArgumentException("고객번호는 필수입니다.");
        }
        if (reqVO.getAcntSeq() == null) {
            throw new IllegalArgumentException("계좌순번은 필수입니다.");
        }

        // 대상 계좌 조회 (+ 사용여부 플래그). selectChrgAcntList 는 acntSeq 필터를 지원한다.
        PEAAutoChargeVO filter = new PEAAutoChargeVO();
        filter.setMcustNo(reqVO.getMcustNo());
        filter.setAcntSeq(reqVO.getAcntSeq());

        List<PEAAutoChargeVO> found = peaAutoChargeDAO.selectChrgAcntList(filter);
        if (found.isEmpty()) {
            throw new IllegalStateException("등록된 충전계좌가 없습니다.");
        }
        PEAAutoChargeVO target = found.get(0);

        if ("Y".equals(target.getAutoChrgUseYn())) {
            throw new IllegalStateException("자동충전에 사용 중인 계좌는 삭제할 수 없습니다. 먼저 자동충전을 해제해주세요.");
        }
        if ("Y".equals(target.getRsvChrgUseYn())) {
            throw new IllegalStateException("예약충전에 사용 중인 계좌는 삭제할 수 없습니다. 먼저 예약충전을 해제해주세요.");
        }

        // 토스 빌링키부터 삭제한다. 토스 삭제가 실패하면 여기서 예외로 끝나 DB 는 그대로 남는다.
        // (순서를 반대로 하면 DB 에서 BILL_KEY 를 NULL 로 지운 뒤 토스 삭제가 실패했을 때, 빌링키를 다시 조회할 수 없어서 토스에 살아 있는 키를 지울 방법이 없어진다)
        deleteTossBillingKey(target);

        // 임시 확인 TODO 세션 로그인 정보로 교체 필요. 현재는 다른 변경 로직과 같이 고객번호를 변경자ID로 쓴다.
        // 변경자IP는 이 메서드가 HttpServletRequest 를 받지 않아 넘기지 않는다 - 매퍼가 기존 값을 그대로 유지한다.
        filter.setChgpId(reqVO.getMcustNo());

        // 논리 삭제(DEL_YN='Y') + 빌링키 제거(BILL_KEY=NULL)
        int deleted = peaAutoChargeDAO.deleteChrgAcnt(filter);
        logger.debug("deleteChrgAcnt end - deleted(DEL_YN 처리한 row 수): {}", deleted);

        // 갱신된 목록 반환
        PEAAutoChargeVO listFilter = new PEAAutoChargeVO();
        listFilter.setMcustNo(reqVO.getMcustNo());
        return peaAutoChargeDAO.selectChrgAcntList(listFilter);
    }

    // ===== 토스 빌링키 삭제 (충전계좌 삭제 시) =====
    // 토스 API: DELETE /v1/billing/{billingKey}  (성공: 200, 본문 없음 / 실패: 에러객체 {code, message})
    // https://docs.tosspayments.com/reference  (빌링키 삭제)

    /**
     * 삭제할 충전계좌의 토스 빌링키를 토스에서 지운다. 성공/실패 결과는 각각 이력 껍데기에 남긴다.
     *  - 빌링키가 없는 계좌(이미 지워졌거나 비어 있음)는 토스를 호출하지 않고 넘어간다.
     *  - 토스 삭제가 실패하면(2xx 가 아니거나 통신 오류) 예외를 던져 이후 DB 처리(논리삭제/BILL_KEY NULL)를 하지 않는다.
     *    그러면 BILL_KEY 가 DB 에 남아 있어 같은 삭제를 다시 시도할 수 있다.
     *  - 토스에서 이미 삭제된 빌링키(code: ALREADY_REMOVED_BILLING_KEY, HTTP 400)는 성공처럼 넘어간다. 그래야 토스만 지워지고 DB 가 남은 계좌도
     *    다시 삭제해서 DB 를 정리할 수 있다. (삭제된 것으로 보고 성공 이력을 남긴다 - statusCode 는 토스가 준 400)
     */
    private void deleteTossBillingKey(PEAAutoChargeVO account) throws Exception {
        String billKey = account.getBillKey();
        if (!hasText(billKey)) {
            logger.info("토스 빌링키 삭제 생략 - 빌링키 없음. mcustNo: {}, acntSeq: {}", account.getMcustNo(), account.getAcntSeq());
            return;
        }

        String secretKey = getTossSecretKey();
        if (secretKey == null || secretKey.isEmpty()) {
            throw new IllegalStateException("토스 시크릿키 환경변수(" + TOSS_SECRET_KEY_ENV + ")가 설정되지 않았습니다.");
        }

        String encodedBillKey = URLEncoder.encode(billKey, StandardCharsets.UTF_8);

        JSONObject tossRes;
        try {
            tossRes = deleteJson(tossApiHost + BILLING_PAYMENT_PATH + encodedBillKey, secretKey);
        } catch (AutoChargeException e) {
            // 토스까지 못 간 통신 오류. 토스 응답(statusCode/code)이 없어서 예외의 코드/메시지를 남긴다.
            saveTossBillingKeyDeleteFailHis(account, null, e.getErrCd(), e.getMessage());
            throw e;
        }

        int statusCode = (Integer) tossRes.get("statusCode");
        if (statusCode >= 200 && statusCode < 300) {
            saveTossBillingKeyDeleteSuccessHis(account, statusCode);
            logger.info("토스 빌링키 삭제 완료 - mcustNo: {}, acntSeq: {}", account.getMcustNo(), account.getAcntSeq());
            return;
        }

        // 토스 에러객체: code / message. 둘 다 비어 있고 statusCode(예: 404)만 오면 토스가 만든 응답이 아닐 수 있다
        // (요청 주소가 틀렸거나, 중간 게이트웨이/프록시가 막은 경우) → 아래 로그의 url/응답 전체로 확인한다.
        String errCode = (String) tossRes.get("code");
        String errMessage = (String) tossRes.get("message");

        // 토스에서는 이미 삭제된 빌링키 (이전에 토스만 지워지고 DB 정리가 안 된 상태에서 다시 삭제한 경우). 이 code 만 성공으로 보고 넘어간다.
        // 예외를 던지지 않으니 호출한 쪽(deleteChrgAcnt)이 이어서 DB 논리삭제(DEL_YN='Y', BILL_KEY=NULL)를 하고 성공으로 응답한다.
        // 응답 예: {"code":"ALREADY_REMOVED_BILLING_KEY","message":"이미 삭제된 빌링키입니다.","statusCode":400}
        // 400 이라고 모두 성공으로 보면 안 된다 - 반드시 이 code 일 때만. 삭제된 것으로 보고 성공 이력을 남긴다(토스가 준 code/message 는 아래 로그로 추적).
        if (TOSS_CODE_ALREADY_REMOVED_BILLING_KEY.equals(errCode)) {
            logger.warn("토스에서 이미 삭제된 빌링키 - 삭제 성공으로 처리하고 DB 를 정리한다 - mcustNo: {}, acntSeq: {}, status: {}, code: {}, message: {}",
                    account.getMcustNo(), account.getAcntSeq(), statusCode, errCode, errMessage);
            saveTossBillingKeyDeleteSuccessHis(account, statusCode);
            return;
        }

        logger.error("토스 빌링키 삭제 실패 - mcustNo: {}, acntSeq: {}, status: {}, code: {}, message: {}, url: {}, response: {}",
                account.getMcustNo(), account.getAcntSeq(), statusCode, errCode, errMessage,
                tossApiHost + BILLING_PAYMENT_PATH + maskKey(encodedBillKey), tossRes);
        saveTossBillingKeyDeleteFailHis(account, statusCode, errCode, errMessage);
        throw new IllegalStateException("토스 빌링키 삭제에 실패했습니다.");
    }

    // 로그에 빌링키 전체를 남기지 않도록 앞 4자리만 보이게 가린다.
    private String maskKey(String key) {
        return key == null || key.length() <= 4 ? "****" : key.substring(0, 4) + "****";
    }

    /**
     * 토스 빌링키 삭제 성공 이력 적재 자리(껍데기). 실제 INSERT 는 회사 프로젝트에서 채운다.
     * 성공은 본문이 없어 HTTP 상태코드(statusCode)만 있다. 빌링키 값 자체는 이력/로그에 남기지 않는다.
     * package-private: 단위테스트에서 오버라이드해서 값을 확인한다. 적재가 실패해도 원래 흐름을 바꾸지 않도록 예외를 삼킨다.
     */
    void saveTossBillingKeyDeleteSuccessHis(PEAAutoChargeVO account, int statusCode) {
        Map<String, Object> hisMap = new HashMap<>();
        hisMap.put("mcustNo", account.getMcustNo());
        hisMap.put("acntSeq", account.getAcntSeq());
        hisMap.put("statusCode", statusCode);

        try {
            // TODO(회사) 여기서 토스 빌링키 삭제 성공 이력 INSERT (hisMap: mcustNo, acntSeq, statusCode)
            logger.info("[토스 빌링키 삭제 성공 이력 적재 자리] {}", hisMap);
        } catch (Exception e) {
            logger.error("토스 빌링키 삭제 성공 이력 적재 실패 - {}", hisMap, e);
        }
    }

    /**
     * 토스 빌링키 삭제 실패 이력 적재 자리(껍데기). 실제 INSERT 는 회사 프로젝트에서 채운다.
     * statusCode: HTTP 상태코드 (통신 오류처럼 토스 응답이 없으면 null), code / message: 토스 에러객체 값
     * (통신 오류면 AutoChargeException 의 errCd / message).
     * package-private: 단위테스트에서 오버라이드해서 값을 확인한다. 적재가 실패해도 원래 흐름(예외)을 바꾸지 않도록 예외를 삼킨다.
     */
    void saveTossBillingKeyDeleteFailHis(PEAAutoChargeVO account, Integer statusCode, String code, String message) {
        Map<String, Object> hisMap = new HashMap<>();
        hisMap.put("mcustNo", account.getMcustNo());
        hisMap.put("acntSeq", account.getAcntSeq());
        hisMap.put("statusCode", statusCode);
        hisMap.put("code", code);
        hisMap.put("message", message);

        try {
            // TODO(회사) 여기서 토스 빌링키 삭제 실패 이력 INSERT (hisMap: mcustNo, acntSeq, statusCode, code, message)
            //   - message 는 컬럼 길이를 넘을 수 있으니 truncateBytes 로 자를 것 (컬럼 길이는 회사 테이블 기준).
            logger.info("[토스 빌링키 삭제 실패 이력 적재 자리] {}", hisMap);
        } catch (Exception e) {
            logger.error("토스 빌링키 삭제 실패 이력 적재 실패 - {}", hisMap, e);
        }
    }

    /**
     * 토스 결제 취소 요청.
     * guides/v2/cancel-payment
     */
    private JSONObject requestTossPaymentCancel(String paymentKey, String cancelReason) throws Exception {
        String secretKey = getTossSecretKey();
        if (secretKey == null || secretKey.isEmpty()) {
            throw new IllegalStateException("토스 시크릿키 환경변수(" + TOSS_SECRET_KEY_ENV + ")가 설정되지 않았습니다.");
        }

        JSONObject requestBody = new JSONObject();
        requestBody.put("cancelReason", cancelReason == null || cancelReason.isEmpty()
                ? "자동충전 결제 취소"
                : cancelReason);

        String encodedPaymentKey = URLEncoder.encode(paymentKey, StandardCharsets.UTF_8);
        JSONObject responseBody = postJson(
                tossApiHost + PAYMENT_PATH + encodedPaymentKey + "/cancel",
                secretKey,
                requestBody);

        int statusCode = (Integer) responseBody.get("statusCode");
        if (statusCode != 200) {
            String tossMessage = (String) responseBody.get("message");
            String tossCode = (String) responseBody.get("code");   // 예: ALREADY_CANCELED_PAYMENT. 난수 테이블 RESP_CD 로 그대로 쓴다
            logger.error("토스 결제 취소 실패 - paymentKey: {}, status: {}, body: {}", paymentKey, statusCode, responseBody);
            throw new AutoChargeException(hasText(tossCode) ? tossCode : "TOSS_CANCEL_FAIL",
                    "토스 결제 취소에 실패했습니다. (" + (tossMessage == null ? "사유 미상" : tossMessage) + ")");
        }

        logger.info("토스 결제 취소 완료 - paymentKey: {}", paymentKey);
        return responseBody;
    }

    /**
     * 자동충전 1/2순위 계좌로 지정하려는 acntSeq가 실제 등록된 계좌(AP_CUST_CHRG_ACNT_MNG)인지 확인한다.
     * 등록되지 않은 계좌면 예외를 던진다.
     */
    private void validateAcntRegistered(String mcustNo, Integer acntSeq) {
        PEAAutoChargeVO filter = new PEAAutoChargeVO();
        filter.setMcustNo(mcustNo);
        filter.setAcntSeq(acntSeq);

        List<PEAAutoChargeVO> acntList = peaAutoChargeDAO.selectChrgAcntList(filter);
        if (acntList == null || acntList.isEmpty()) {
            logger.warn("등록되지 않은 계좌로 자동충전 설정 시도 - mcustNo: {}, acntSeq: {}", mcustNo, acntSeq);
            throw new IllegalStateException("등록되지 않은 계좌입니다. acntSeq: " + acntSeq);
        }
    }

    /**
     * 등록 계좌(1순위/2순위)의 빌링키 조회 및 검증. 1순위, 2순위 순으로 정렬되어 반환된다.
     * acntSeq를 주면 그 계좌 1건만 조회한다(1/2순위로 등록된 계좌가 아니면 없는 것으로 본다).
     * 계좌 미등록 또는 빌링키가 없으면 예외를 던진다.
     */
    private List<PEAAutoChargeVO> validationBillingKey(String mcustNo, Integer acntSeq) {
        if (mcustNo == null || mcustNo.isEmpty()) {
            logger.warn("빌링키 조회 요청값 없음");
            throw new IllegalStateException("등록된 계좌 또는 빌링키가 존재하지 않습니다.");
        }

        List<PEAAutoChargeVO> acntList = peaAutoChargeDAO.selectBillingKey(mcustNo, acntSeq);
        if (acntList == null || acntList.isEmpty()) {
            logger.warn("등록된 계좌/빌링키 없음 - mcustNo: {}", mcustNo);
            throw new IllegalStateException("등록된 계좌 또는 빌링키가 존재하지 않습니다.");
        }

        logger.info("빌링키 조회 완료 - mcustNo: {}, 등록계좌 수: {}", mcustNo, acntList.size());
        return acntList;
    }

    /**
     * 토스 빌링키 자동결제 요청.
     * 참조: https://docs.tosspayments.com/guides/v2/billing/integration-api
     */
    private JSONObject  requestTossBillingPayment(PEAAutoChargeVO billingInfo, PEAAutoChargeReq.Charge reqVO, int chargeAmt,
                                                  boolean notifyOnFail) throws Exception {
        String billKey = billingInfo.getBillKey();
        String customerKey = billingInfo.getCustKey();

        if (billKey == null || billKey.isEmpty()) {
            throw new IllegalStateException("토스 빌링키가 없습니다.");
        }
        if (customerKey == null || customerKey.isEmpty()) {
            throw new IllegalStateException("토스 customerKey가 없습니다.");
        }

        String secretKey = getTossSecretKey();
        if (secretKey == null || secretKey.isEmpty()) {
            throw new IllegalStateException("토스 시크릿키 환경변수(" + TOSS_SECRET_KEY_ENV + ")가 설정되지 않았습니다.");
        }

        String orderId = makeOrderId(reqVO);
        JSONObject requestBody = new JSONObject();
        requestBody.put("customerKey", customerKey);
        requestBody.put("amount", chargeAmt);
        requestBody.put("orderId", orderId);
        requestBody.put("orderName", reqVO.getOrderName() == null || reqVO.getOrderName().isEmpty()
                ? "자동충전"
                : reqVO.getOrderName());
        requestBody.put("customerEmail", reqVO.getCustomerEmail());
        requestBody.put("customerName", reqVO.getCustomerName());

        String encodedBillKey = URLEncoder.encode(billKey, StandardCharsets.UTF_8);
        String billingPaymentUrl = tossApiHost + BILLING_PAYMENT_PATH + encodedBillKey;

        // [테스트 전용] 요청 body 에 tossTestCode 가 있으면 토스가 그 에러로 실패 응답하게 하는 헤더를 붙여서 보낸다. 없으면 평소와 똑같이 보낸다.
        String tossTestCode = resolveTossTestCode(secretKey, reqVO.getTossTestCode());
        JSONObject responseBody;
        try {
            if (tossTestCode == null) {
                responseBody = postJson(billingPaymentUrl, secretKey, requestBody);
            } else {
                logger.warn("[테스트] 토스 빌링 결제에 {} 헤더를 붙여 실패를 재현합니다 - mcustNo: {}, code: {}",
                        TOSS_TEST_CODE_HEADER, reqVO.getMcustNo(), tossTestCode);
                responseBody = postJson(billingPaymentUrl, secretKey, requestBody, tossTestCode);
            }
        } catch (AutoChargeException e) {
            // 토스 응답을 못 받은 통신 예외(연결/응답 시간 초과 등, postJson 이 CONN_ERROR 로 던진다) = 결제 승인 타임아웃.
            // 응답만 못 받았을 뿐 토스에서는 결제가 됐을 수 있다 - 이 경우의 결과 확인은 별도로 필요하다.
            if (CONN_ERROR_CD.equals(e.getErrCd())) {
                logger.error("토스 빌링 결제 승인 타임아웃 - orderId: {}, mcustNo: {}", orderId, reqVO.getMcustNo());
                notifyAutoChargeFailByReason(reqVO.getMcustNo(), chargeAmt, TossChargeFailReason.PAYMENT_TIMEOUT);
                throw new AutoChargeException(CONN_ERROR_CD, TossChargeFailReason.PAYMENT_TIMEOUT.getLabel(), e);
            }
            throw e;
        }

        int statusCode = (Integer) responseBody.get("statusCode");
        if (statusCode != 200) {
            // 토스 실패 응답은 {"code": "...", "message": "..."} 형태. 어떤 사유로 실패했는지 코드/메시지를 남긴다.
            logger.error("토스 빌링 결제 실패 - orderId: {}, status: {}, code: {}, message: {}",
                    orderId, statusCode, responseBody.get("code"), responseBody.get("message"));
            String tossCode = (String) responseBody.get("code");
            if (notifyOnFail) {   // 다음 순위 계좌로 재시도할 실패면 알림톡을 보내지 않는다
                notifyAutoChargeFail(reqVO.getMcustNo(), chargeAmt, tossCode);
            }
            String respCd = TossChargeFailReason.fromTossCode(tossCode).toCode();
            throw new AutoChargeException(respCd == null ? BILLING_FAILED_CD : respCd, buildTossFailMessage(tossCode, statusCode));
        }




        logger.info("토스 빌링 결제 완료 - orderId: {}", orderId);
        return responseBody;
    }

    /**
     * 토스 결제 실패 예외 메시지. 토스 code 가 실패 사유(TossChargeFailReason)와 매칭되면 그 사유 문구(예: 연동 계좌 잔액 부족),
     * 매칭되지 않으면(기본값 TOSS_ERROR_DEFAULT) "토스 결제 오류 : {code}". code 가 없으면(토스가 JSON 에 code 를 안 준 경우) HTTP 상태로 대신한다.
     * 이 메시지는 실패 이력(ERR_MSG_CNTN)과 난수 결제KEY 테이블 응답메시지(RESP_MSG)에도 그대로 남는다.
     * package-private: 단위테스트에서 직접 호출해 검증한다.
     */
    String buildTossFailMessage(String tossCode, int statusCode) {
        TossChargeFailReason reason = TossChargeFailReason.fromTossCode(tossCode);
        String detail = hasText(tossCode) ? tossCode.trim() : "HTTP " + statusCode;
        return reason.toMessage(detail);
    }

    /**
     * 토스 결제 실패 code 가 안내할 수 있는 실패 사유(TossChargeFailReason)와 매칭되면 고객에게 실패 알림톡을 보낸다.
     * 매칭되지 않는 code 는 보내지 않는다. 알림톡 발송이 실패해도 원래 실패 처리(이력 저장, 예외)를 가리면 안 되므로 로그만 남긴다.
     * package-private: 단위테스트에서 직접 호출해 검증한다.
     */
    void notifyAutoChargeFail(String mcustNo, int chargeAmt, String tossCode) {
        notifyAutoChargeFailByReason(mcustNo, chargeAmt, TossChargeFailReason.fromTossCode(tossCode));
    }

    /** 실패 사유가 이미 정해진 경우(예: 결제 승인 타임아웃). reason 이 null 이거나 알림톡 대상이 아니면(기본값 TOSS_ERROR_DEFAULT) 보내지 않는다. */
    void notifyAutoChargeFailByReason(String mcustNo, int chargeAmt, TossChargeFailReason reason) {
        if (reason == null || !reason.isNotifiable()) {
            return;
        }
        if (alimtalkSender == null) {
            logger.warn("알림톡 발송기가 없어 자동충전 실패 알림톡을 보내지 않습니다 - mcustNo: {}, reason: {}", mcustNo, reason);
            return;
        }
        try {
            alimtalkSender.sendAutoChargeFail(mcustNo, reason, chargeAmt);
        } catch (Exception e) {
            logger.error("자동충전 실패 알림톡 발송 실패 - mcustNo: {}, reason: {}", mcustNo, reason, e);
        }
    }

    private String makeOrderId(PEAAutoChargeReq.Charge reqVO) {
        if (reqVO.getOrderId() != null && !reqVO.getOrderId().isEmpty()) {
            return reqVO.getOrderId();
        }
        return "AUTO_CHARGE_" + reqVO.getMcustNo() + "_"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
    }

    /**
     * 토스 API에 HTTP POST 요청을 보내고 JSON 응답을 파싱하여 반환한다.
     * 단위 테스트(같은 패키지)에서 직접 호출할 수 있도록 package-private으로 둔다.
     */
    JSONObject postJson(String urlStr, String secretKey, JSONObject requestBody) throws Exception {
        return postJson(urlStr, secretKey, requestBody, null);
    }

    /**
     * 위 postJson 과 같고, tossTestCode 가 있으면 TossPayments-Test-Code 헤더를 더 붙인다. (테스트 전용. null 이면 붙이지 않는다)
     * 단위 테스트가 3개짜리 postJson 을 가짜로 바꿔 끼우기 때문에, 평소 호출은 계속 3개짜리를 부르고 헤더가 필요할 때만 이 메서드를 부른다.
     */
    JSONObject postJson(String urlStr, String secretKey, JSONObject requestBody, String tossTestCode) throws Exception {
        String auth = Base64.getEncoder().encodeToString((secretKey + ":").getBytes(StandardCharsets.UTF_8));

        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                .uri(URI.create(urlStr))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Basic " + auth)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody.toJSONString(), StandardCharsets.UTF_8));

        if (hasText(tossTestCode)) {
            requestBuilder.header(TOSS_TEST_CODE_HEADER, tossTestCode);
        }

        HttpRequest request = requestBuilder.build();

        HttpResponse<String> response;
        try {
            response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            logger.error("토스 API 연결 실패 - url: {}", urlStr, e);
            throw new AutoChargeException("CONN_ERROR", "토스 서버와 통신 중 오류가 발생했습니다. (" + e.getMessage() + ")", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.error("토스 API 요청이 중단됨 - url: {}", urlStr, e);
            throw new AutoChargeException("CONN_ERROR", "토스 서버 요청이 중단되었습니다. (" + e.getMessage() + ")", e);
        }

        JSONObject responseBody = (JSONObject) new JSONParser().parse(response.body());
        responseBody.put("statusCode", response.statusCode());
        return responseBody;
    }

    /**
     * 토스 DELETE 호출 (빌링키 삭제). postJson 을 복사해서 호출 방식만 바꾼 독립 메서드다(다른 메서드를 안 건드리고 이 메서드만 붙이면 됨).
     * postJson 과 다른 점은 두 가지뿐이다.
     *  1) 요청 방식이 POST 가 아니라 DELETE (요청 본문 없음, Content-Type 헤더 없음)
     *  2) 성공(200)은 응답 본문이 비어 있어서, postJson 처럼 바로 JSON 파싱하면 빈 문자열에서 예외가 난다 → 본문이 비어 있으면 빈 JSON 으로 둔다
     *     (JSON 이 아닌 본문, 예: 프록시의 HTML 404 는 "rawBody" 키에 앞 500자를 담아 돌려준다)
     * postJson 과 같은 이유로 package-private: 단위테스트에서 오버라이드한다.
     */
    JSONObject deleteJson(String urlStr, String secretKey) throws Exception {
        String auth = Base64.getEncoder().encodeToString((secretKey + ":").getBytes(StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(urlStr))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Basic " + auth)
                .DELETE()
                .build();

        HttpResponse<String> response;
        try {
            response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            logger.error("토스 API 연결 실패 - url: {}", urlStr, e);
            throw new AutoChargeException("CONN_ERROR", "토스 서버와 통신 중 오류가 발생했습니다. (" + e.getMessage() + ")", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.error("토스 API 요청이 중단됨 - url: {}", urlStr, e);
            throw new AutoChargeException("CONN_ERROR", "토스 서버 요청이 중단되었습니다. (" + e.getMessage() + ")", e);
        }

        String body = response.body();
        JSONObject responseBody = new JSONObject();
        if (body != null && !body.trim().isEmpty()) {
            try {
                responseBody = (JSONObject) new JSONParser().parse(body);
            } catch (org.json.simple.parser.ParseException e) {
                // JSON 이 아닌 응답(예: 게이트웨이/프록시가 돌려준 HTML 404). 원인 파악용으로 본문을 그대로 남긴다.
                responseBody.put("rawBody", body.length() > 500 ? body.substring(0, 500) : body);
            }
        }
        responseBody.put("statusCode", response.statusCode());
        return responseBody;
    }
}
