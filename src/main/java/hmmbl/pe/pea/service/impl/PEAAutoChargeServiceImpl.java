package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.PayMethod;
import hmmbl.pe.pea.exception.AutoChargeException;
import hmmbl.pe.pea.service.PEAAutoChargeService;
import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.util.PEAAutoChargeUtil;
import hmmbl.pe.pea.vo.PEAAutoChargeReq;
import hmmbl.pe.pea.vo.PEAAutoChargeResVO;
import hmmbl.pe.pea.vo.PEAAutoChargeVO;
import hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO;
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
    //TOSS_SECRET_KEY=test_sk_eqRGgYO1r5jywQJZqn518QnN2Eya
//    TOSS_SECRET_KEY=test_sk_DpexMgkW36oknkdeNL6BVGbR5ozO

    // 문서(AP_CUST_PNT_AUTO_CHRG_HIS.md) 참조
    private static final String CHRG_TYPE_AUTO    = "01"; // 충전유형구분코드: 자동
    // 임시 확인
    private static final String RSV_GBCD_NA       = "00"; // 예약충전 전용 구분코드: 자동충전 건은 해당없음
    // 문서(공통코드.md, PROC_RST_GBCD) 참조
    private static final String PROC_RST_SUCCESS  = "01"; // 처리결과구분코드: 성공
    // 문서(공통코드.md, PROC_RST_GBCD) 참조
    private static final String PROC_RST_FAIL     = "02"; // 처리결과구분코드: 실패
    // 임시 확인 (취소 코드값은 위키 캡처에 없었음, 성공/실패만 확인됨)
    private static final String PROC_RST_CANCEL   = "03"; // 처리결과구분코드: 취소

    // 문서(공통코드.md, RSV_CHRG_PRD_GBCD - 실컬럼명은 RSV_CHRG_PRID_GBCD) 참조
    // 2026-09 실제 데이터 확인 결과 01=매주, 02=매월로 확인됨 (기존 문서엔 반대로 잘못 적혀있었음, 정정)
    private static final String RSV_CHRG_PRID_WEEKLY  = "01"; // 예약충전주기구분코드: 매주
    private static final String RSV_CHRG_PRID_MONTHLY = "02"; // 예약충전주기구분코드: 매월
    // 문서(CM_CD_MST.md, RSV_CHRG_DLU_GBCD - SQL Developer 실조회 확인) 참조
    private static final String RSV_CHRG_DLU_LAST_DAY = "08"; // 예약충전일구분코드: 말일
    private static final String RSV_CHRG_DLU_DIRECT   = "09"; // 예약충전일구분코드: 직접입력 (01~07은 요일코드 그대로 사용)
    private static final DateTimeFormatter YYYYMMDD_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    private final PEAAutoChargeDAO peaAutoChargeDAO;

    /** 빌링키 발급 및 저장. */
    @Override
    public PEAAutoChargeResVO issueBillingKey(PEAAutoChargeReq.BillingAuthIssue reqVO, HttpServletRequest request) throws Exception {
        logger.debug("issueBillingKey start");

        PayMethod payMethod = PayMethod.of(reqVO.getPayMethod());
        logger.debug("issueBillingKey payMethod: {}", payMethod);

        String secretKey = System.getenv(TOSS_SECRET_KEY_ENV);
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

        // 새로 발급한 계좌를 자동충전 신청내역의 1순위로 자동 등록한다.
        // 이미 1순위에 다른 계좌가 있으면 그 계좌를 2순위로 밀어내고(기존 2순위는 버림) 새 계좌를 1순위에 넣는다.
        registerNewAcntAsAutoChrgPriority1(reqVO.getMcustNo(), acntSeq, request.getRemoteAddr());

        PEAAutoChargeResVO resVO = new PEAAutoChargeResVO();
        resVO.setMcustNo(reqVO.getMcustNo());

        logger.debug("issueBillingKey end");
        return resVO;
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

    /** 자동충전 결제 요청. */
    @Override
    public PEAAutoChargeResVO requestAutoCharge(PEAAutoChargeReq.Charge reqVO) throws Exception {
        logger.debug("requestAutoCharge start");

        PayMethod payMethod = PayMethod.of(reqVO.getPayMethod());
        logger.debug("requestAutoCharge payMethod: {}", payMethod);

        List<PEAAutoChargeVO> billingAccounts = validationBillingKey(reqVO.getMcustNo());

        int maxChargeAmt = peaAutoChargeDAO.selectMaxChargeAmt();
        int chargeAmt = PEAAutoChargeUtil.calculateChargeAmount(reqVO.getChargeAmt(), maxChargeAmt);
        logger.info("자동충전 금액 산정 완료 - mcustNo: {}, 요청금액: {}, 충전금액: {}",
                reqVO.getMcustNo(), reqVO.getChargeAmt(), chargeAmt);

        // 1순위 계좌로 결제 시도, 실패하면 2순위 계좌로 재시도한다.
        PEAAutoChargeVO usedAcnt = null;
        JSONObject tossPayment = null;
        Exception lastFailure = null;
        int attemptSeq = 0;

        for (PEAAutoChargeVO acnt : billingAccounts) {
            attemptSeq++;

            Map<String, Object> attemptHisParams = new HashMap<>();
            attemptHisParams.put("mcustNo", reqVO.getMcustNo());
            attemptHisParams.put("chargeAmt", chargeAmt);
            attemptHisParams.put("acntSeq", acnt.getAcntSeq());
            attemptHisParams.put("bankGbcd", acnt.getBankGbcd());
            attemptHisParams.put("acntNo", acnt.getAcntNo());
            attemptHisParams.put("bankAcntNm", acnt.getBankAcntNm());

            try {
                tossPayment = requestTossBillingPayment(acnt, reqVO, chargeAmt);
                usedAcnt = acnt;
                break;
            } catch (Exception e) {
                lastFailure = e;
                attemptHisParams.put("realChrgAmt", 0);
                attemptHisParams.put("procRstGbcd", PROC_RST_FAIL);
                attemptHisParams.put("errMsgCntn", e.getMessage());
                insertAutoChrgHis(attemptHisParams);
                logger.warn("빌링 결제 실패({}/{}번째 시도, acntSeq: {}), 다음 우선순위 계좌로 재시도 - mcustNo: {}",
                        attemptSeq, billingAccounts.size(), acnt.getAcntSeq(), reqVO.getMcustNo());
            }
        }

        if (tossPayment == null) {
            String errCd = lastFailure instanceof AutoChargeException
                    ? ((AutoChargeException) lastFailure).getErrCd()
                    : "BILLING_ALL_FAILED";
            String message = String.format(
                    "등록계좌 %d건 모두 자동충전 결제 실패 (마지막 시도 %d/%d번째, acntSeq=%d) - %s",
                    billingAccounts.size(), attemptSeq, billingAccounts.size(),
                    billingAccounts.get(attemptSeq - 1).getAcntSeq(),
                    lastFailure == null ? "사유 미상" : lastFailure.getMessage());
            throw new AutoChargeException(errCd, message, lastFailure);
        }

        Map<String, Object> hisParams = new HashMap<>();
        hisParams.put("mcustNo", reqVO.getMcustNo());
        hisParams.put("chargeAmt", chargeAmt);
        hisParams.put("acntSeq", usedAcnt.getAcntSeq());
        hisParams.put("bankGbcd", usedAcnt.getBankGbcd());
        hisParams.put("acntNo", usedAcnt.getAcntNo());
        hisParams.put("bankAcntNm", usedAcnt.getBankAcntNm());

        String paymentKey = (String) tossPayment.get("paymentKey");
        String orderId = (String) tossPayment.get("orderId");
        Number totalAmount = (Number) tossPayment.get("totalAmount");
        int realChrgAmt = totalAmount == null ? chargeAmt : totalAmount.intValue();
        hisParams.put("paymentKey", paymentKey);
        hisParams.put("orderId", orderId);
        hisParams.put("realChrgAmt", realChrgAmt);

        boolean niceSuccess = requestNiceCharge(reqVO.getMcustNo(), realChrgAmt);
        if (!niceSuccess) {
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
            throw new IllegalStateException(errMsg);
        }

        hisParams.put("procRstGbcd", PROC_RST_SUCCESS);
        insertAutoChrgHis(hisParams);

        PEAAutoChargeResVO resVO = new PEAAutoChargeResVO();
        resVO.setMcustNo(usedAcnt.getMcustNo());
        resVO.setBillKey(usedAcnt.getBillKey());
        resVO.setPaymentKey(paymentKey);
        resVO.setOrderId(orderId);
        resVO.setStatus((String) tossPayment.get("status"));
        resVO.setMessage("자동충전 결제 요청 완료");

        logger.debug("requestAutoCharge end");
        return resVO;
    }

    /**
     * 자동충전 결제 이력(AP_CUST_PNT_AUTO_CHRG_HIS) 등록.
     * params 키: mcustNo, paymentKey, orderId, chargeAmt(Integer), realChrgAmt(Integer),
     *            acntSeq(Integer), bankGbcd, acntNo, bankAcntNm, procRstGbcd, errMsgCntn, errCd(선택, 없으면 실패 시 "TOSS_FAIL")
     */
    private void insertAutoChrgHis(Map<String, Object> params) {
        String procRstGbcd = (String) params.get("procRstGbcd");
        String acntNo = (String) params.get("acntNo");
        String errMsgCntn = (String) params.get("errMsgCntn");

        PEAPntAutoChrgHisVO hisVO = new PEAPntAutoChrgHisVO();
        hisVO.setMcustNo((String) params.get("mcustNo"));
        hisVO.setPaymentKey((String) params.get("paymentKey"));
        hisVO.setOrderId((String) params.get("orderId"));
        hisVO.setChrgTypeGbcd(CHRG_TYPE_AUTO);
        hisVO.setRsvChrgMthdGbcd(RSV_GBCD_NA);
        hisVO.setRsvChrgPrdGbcd(RSV_GBCD_NA);
        hisVO.setAcntChrgAmt((Integer) params.get("chargeAmt"));
        hisVO.setRealChrgAmt((Integer) params.get("realChrgAmt"));
        hisVO.setAcntSeq((Integer) params.get("acntSeq"));
        hisVO.setBankGbcd((String) params.get("bankGbcd"));
        // Oracle은 빈 문자열('')을 NULL로 취급하므로 NOT NULL 컬럼엔 플레이스홀더("-")를 사용한다.
        // 계좌번호는 빌링키 발급 시점(issueBillingKey)에 저장되나, 그 이전에 등록된 계좌는 없을 수 있어 방어 처리.
        hisVO.setAcntNo(acntNo == null || acntNo.isEmpty() ? "-" : acntNo);
        hisVO.setBankAcntNm((String) params.get("bankAcntNm"));
        hisVO.setProcRstGbcd(procRstGbcd);
        // Oracle은 빈 문자열('')을 NULL로 취급하므로 NOT NULL 컬럼엔 플레이스홀더("-")를 사용한다.
        String errCd = (String) params.get("errCd");
        if (errCd == null) {
            errCd = PROC_RST_FAIL.equals(procRstGbcd) ? "TOSS_FAIL" : "-";
        }
        hisVO.setErrCd(errCd);
        hisVO.setErrMsgCntn(errMsgCntn == null ? "-" : truncate(errMsgCntn, 300));
        peaAutoChargeDAO.insertPntAutoChrgHis(hisVO);
    }

    /**
     * NICE 웹소켓 포인트 충전 요청. (전문코드 0105, docs/project/나이스페이-웹소켓-충전전문.md 참고)
     * TODO 회사에서 쓰는 NICE 충전 함수로 본문 교체 예정. 현재는 미구현 스텁.
     *
     * @return 충전 성공 여부 (true=성공, false=실패)
     */
    private boolean requestNiceCharge(String mcustNo, int chargeAmt) {
        // TODO 회사 NICE 충전 함수로 교체 필요
        return true;
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() > maxLength ? value.substring(0, maxLength) : value;
    }

    /** 자동충전 결제 취소 요청. */
    @Override
    public PEAAutoChargeResVO cancelAutoCharge(PEAAutoChargeReq.Cancel reqVO) throws Exception {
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
        hisParams.put("paymentKey", reqVO.getPaymentKey());
        hisParams.put("orderId", originalHis.getOrderId());
        hisParams.put("chargeAmt", originalHis.getAcntChrgAmt());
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

        hisParams.put("procRstGbcd", PROC_RST_CANCEL);
        insertAutoChrgHis(hisParams);

        PEAAutoChargeResVO resVO = new PEAAutoChargeResVO();
        resVO.setMcustNo(reqVO.getMcustNo());
        resVO.setPaymentKey(reqVO.getPaymentKey());
        resVO.setStatus((String) tossCancel.get("status"));
        resVO.setMessage("자동충전 결제 취소 완료");

        logger.debug("cancelAutoCharge end");
        return resVO;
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
     * 화면 표시용 "충전 일정" 문구 조합. 예: "매월 말일 오전 00시", "매주 월요일 오전 00시", "매월 15일 오전 00시".
     * "오전 00시"는 예약충전 공통 고정 실행시각(사용가이드 안내문구 기준)이라 DB값이 아니라 상수로 붙인다.
     */
    private String buildRsvChrgScheduleNm(PEARsvChrgReqDtlVO rsvChrg) {
        String pridNm = rsvChrg.getRsvChrgPridNm() != null ? rsvChrg.getRsvChrgPridNm() : "";
        String dluPart;
        if (RSV_CHRG_DLU_DIRECT.equals(rsvChrg.getRsvChrgDluGbcd())) {
            dluPart = rsvChrg.getRsvChrgDlu() + "일";
        } else {
            // 01~07(요일) / 08(말일)은 CM_CD_MST.CD_NM(뒤에 "요일"/"말일" 그대로 표시)을 그대로 사용
            dluPart = rsvChrg.getRsvChrgDluGbcdNm() != null ? rsvChrg.getRsvChrgDluGbcdNm() : "";
            if (!RSV_CHRG_DLU_LAST_DAY.equals(rsvChrg.getRsvChrgDluGbcd()) && !dluPart.isEmpty()) {
                dluPart = dluPart + "요일"; // CD_NM이 "월"/"화"처럼 요일 한 글자만 있는 경우 보완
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
        String dluGbcd = rsvChrg.getRsvChrgDluGbcd();
        if (pridGbcd == null || dluGbcd == null) {
            return null;
        }

        if (RSV_CHRG_PRID_WEEKLY.equals(pridGbcd)) {
            // "매주"인데 dluGbcd가 요일코드(01~07)가 아니면(예: 08=말일, 09=직접입력이 잘못 들어온 경우)
            // DayOfWeek.of()가 DateTimeException을 던져서 조회 전체가 죽으므로, 요일코드일 때만 진입.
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
            if (RSV_CHRG_DLU_LAST_DAY.equals(dluGbcd)) {
                LocalDate thisMonthLastDay = YearMonth.from(today).atEndOfMonth();
                return thisMonthLastDay.isAfter(today) ? thisMonthLastDay : YearMonth.from(today).plusMonths(1).atEndOfMonth();
            }
            if (RSV_CHRG_DLU_DIRECT.equals(dluGbcd)) {
                Integer targetDay = parseChargeDay(rsvChrg.getRsvChrgDlu());
                if (targetDay == null) {
                    logger.warn("직접입력인데 rsvChrgDlu 값이 올바르지 않음 - mcustNo: {}, reqSeq: {}, rsvChrgDlu: {}",
                            rsvChrg.getMcustNo(), rsvChrg.getReqSeq(), rsvChrg.getRsvChrgDlu());
                    return null;
                }
                LocalDate thisMonthTarget = clampToMonth(YearMonth.from(today), targetDay);
                if (thisMonthTarget.isAfter(today)) {
                    return thisMonthTarget;
                }
                return clampToMonth(YearMonth.from(today).plusMonths(1), targetDay);
            }
        }

        return null; // TODO 미확인: 위 조합 외의 케이스(예: 매월 + 요일코드)는 실제 사용 여부 확인 필요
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
     * validateRsvChrgDlu()에서 직접입력을 1~28로 이미 막아두므로 정상 등록 데이터에선 사실상 안 탈 방어 로직이고,
     * 검증 추가 이전에 등록된 레거시 데이터(29~30)가 있을 경우를 대비해 남겨둔다.
     */
    private LocalDate clampToMonth(YearMonth yearMonth, int day) {
        int clampedDay = Math.min(day, yearMonth.lengthOfMonth());
        return yearMonth.atDay(clampedDay);
    }

    /**
     * 예약충전일구분코드=09(직접입력)일 때 1~28만 허용한다.
     * 29일 이후는 매월 길이가 달라서(2월 등) 애매해지는데, 이 시스템엔 이미 "말일"(08)이라는
     * 명확한 전용 옵션이 있으므로 직접입력에서 굳이 29~31을 허용해 혼란을 만들 필요가 없다.
     */
    private void validateRsvChrgDlu(String rsvChrgDluGbcd, String rsvChrgDlu) {
        if (!RSV_CHRG_DLU_DIRECT.equals(rsvChrgDluGbcd)) {
            return;
        }
        if (rsvChrgDlu == null || rsvChrgDlu.isEmpty()) {
            throw new IllegalStateException("직접입력을 선택한 경우 예약충전일을 입력해야 합니다.");
        }
        int day;
        try {
            day = Integer.parseInt(rsvChrgDlu);
        } catch (NumberFormatException e) {
            throw new IllegalStateException("예약충전일은 숫자로 입력해야 합니다.");
        }
        if (day < 1 || day > 28) {
            throw new IllegalStateException("예약충전일은 1~28일만 지정할 수 있습니다. 29일 이후로 매월 충전하려면 '말일'을 선택해주세요.");
        }
    }

    /**
     * 동일 스케줄(충전방법+주기+일구분+충전일)이 이미 등록돼있는지 확인한다. 있으면 예외를 던진다.
     * 계좌/금액은 판정 기준에서 뺐다 - "언제 실행되는지"가 같으면 계좌·금액이 달라도 중복이라서.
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
        validateRsvChrgDlu(reqVO.getRsvChrgDluGbcd(), reqVO.getRsvChrgDlu());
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
        rsvVO.setAcntChrgAmt(reqVO.getAcntChrgAmt());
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

    /** 고객별 등록계좌 목록 조회. 계좌별 autoChrgUseYn / rsvChrgUseYn / deletableYn 는 쿼리에서 계산해서 내려온다. */
    @Override
    public List<PEAAutoChargeVO> getChrgAcntList(PEAAutoChargeReq.ChrgAcntInquiry reqVO) throws Exception {
        logger.debug("getChrgAcntList start");

        PEAAutoChargeVO filter = new PEAAutoChargeVO();
        filter.setMcustNo(reqVO.getMcustNo());

        List<PEAAutoChargeVO> acntList = peaAutoChargeDAO.selectChrgAcntList(filter);
        logger.debug("getChrgAcntList end - size: {}", acntList.size());
        return acntList;
    }

    /**
     * 충전계좌 삭제.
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

        int deleted = peaAutoChargeDAO.deleteChrgAcnt(filter);
        logger.debug("deleteChrgAcnt end - deleted: {}", deleted);

        // 갱신된 목록 반환
        PEAAutoChargeVO listFilter = new PEAAutoChargeVO();
        listFilter.setMcustNo(reqVO.getMcustNo());
        return peaAutoChargeDAO.selectChrgAcntList(listFilter);
    }

    /**
     * 토스 결제 취소 요청.
     * guides/v2/cancel-payment
     */
    private JSONObject requestTossPaymentCancel(String paymentKey, String cancelReason) throws Exception {
        String secretKey = System.getenv(TOSS_SECRET_KEY_ENV);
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
            logger.error("토스 결제 취소 실패 - paymentKey: {}, status: {}, body: {}", paymentKey, statusCode, responseBody);
            throw new IllegalStateException("토스 결제 취소에 실패했습니다. (" + (tossMessage == null ? "사유 미상" : tossMessage) + ")");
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
     * 계좌 미등록 또는 빌링키가 없으면 예외를 던진다.
     */
    private List<PEAAutoChargeVO> validationBillingKey(String mcustNo) {
        if (mcustNo == null || mcustNo.isEmpty()) {
            logger.warn("빌링키 조회 요청값 없음");
            throw new IllegalStateException("등록된 계좌 또는 빌링키가 존재하지 않습니다.");
        }

        List<PEAAutoChargeVO> acntList = peaAutoChargeDAO.selectBillingKey(mcustNo);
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
    private JSONObject requestTossBillingPayment(PEAAutoChargeVO billingInfo, PEAAutoChargeReq.Charge reqVO, int chargeAmt)
            throws Exception {
        String billKey = billingInfo.getBillKey();
        String customerKey = billingInfo.getCustKey();

        if (billKey == null || billKey.isEmpty()) {
            throw new IllegalStateException("토스 빌링키가 없습니다.");
        }
        if (customerKey == null || customerKey.isEmpty()) {
            throw new IllegalStateException("토스 customerKey가 없습니다.");
        }

        String secretKey = System.getenv(TOSS_SECRET_KEY_ENV);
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
        JSONObject responseBody = postJson(
                tossApiHost + BILLING_PAYMENT_PATH + encodedBillKey,
                secretKey,
                requestBody);

        int statusCode = (Integer) responseBody.get("statusCode");
        if (statusCode != 200) {
            logger.error("토스 빌링 결제 실패 - status: {}, body: {}", statusCode, responseBody);
            throw new IllegalStateException("토스 빌링 결제에 실패했습니다.");
        }




        logger.info("토스 빌링 결제 완료 - orderId: {}", orderId);
        return responseBody;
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
        String auth = Base64.getEncoder().encodeToString((secretKey + ":").getBytes(StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(urlStr))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Basic " + auth)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody.toJSONString(), StandardCharsets.UTF_8))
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

        JSONObject responseBody = (JSONObject) new JSONParser().parse(response.body());
        responseBody.put("statusCode", response.statusCode());
        return responseBody;
    }
}
