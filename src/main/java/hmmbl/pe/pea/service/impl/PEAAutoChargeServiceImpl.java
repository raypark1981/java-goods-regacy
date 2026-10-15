package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.PayMethod;
import hmmbl.pe.pea.exception.AutoChargeException;
import hmmbl.pe.pea.service.PEAAutoChargeService;
import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.service.dao.PEAOtcDAO;
import hmmbl.pe.pea.util.PEAAutoChargeUtil;
import hmmbl.pe.pea.vo.CustInfoVO;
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
    private static final String POS_ORDER_ID_PREFIX = "POS_"; // autoChargePos 의 토스 orderId = POS_ + 결제KEY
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

        // 결제수단은 항상 자동충전용 빌링(PayMethod.BILL_AUTO)이라 요청으로 받지 않는다.
        // reqVO 의 mcustNo/customerEmail/customerName 은 호출하는 쪽이 채워서 넘긴다
        // (회사: 일반 API 는 세션(로그인) 정보, POS 는 selectAutoChrgTargetInfo 가 난수 결제KEY → DB 조회).

        // acntSeq가 있으면 그 계좌 1건, 없으면 1순위/2순위 전체가 1순위 먼저 정렬돼 내려오므로 첫 번째가 1순위 계좌다.
        // 2순위 재시도는 하지 않는다(예약충전 배치 쪽과 동일 방침) - 1순위만 시도.
        PEAAutoChargeVO billingAcnt = validationBillingKey(reqVO.getMcustNo(), reqVO.getAcntSeq()).get(0);

        // AVLB_PNT(가용포인트)는 한도(50만/200만) - 현재잔액이 이미 반영되어 나오는 값이라
        // 최대충전가능금액으로 그대로 쓰면 된다. 행이 없으면(포인트 이력 없음) 0으로 처리한다.
        Integer avlbPnt = peaAutoChargeDAO.selectAvlbPnt(reqVO.getMcustNo());
        int maxChargeableAmt = avlbPnt == null ? 0 : avlbPnt;
        int chargeAmt = PEAAutoChargeUtil.calculateChargeAmount(reqVO.getChargeAmt(), maxChargeableAmt);
        logger.info("자동충전 금액 산정 완료 - mcustNo: {}, 요청금액: {}, 최대충전가능금액(가용포인트): {}, 충전금액: {}",
                reqVO.getMcustNo(), reqVO.getChargeAmt(), maxChargeableAmt, chargeAmt);

        JSONObject tossPayment;
        try {
            tossPayment = requestTossBillingPayment(billingAcnt, reqVO, chargeAmt);
        } catch (Exception e) {
            Map<String, Object> failHisParams = new HashMap<>();
            failHisParams.put("mcustNo", reqVO.getMcustNo());
            failHisParams.put("tranTypeGbcd", TRAN_TYPE_CHRG);
            failHisParams.put("acntSeq", billingAcnt.getAcntSeq());
            failHisParams.put("bankGbcd", billingAcnt.getBankGbcd());
            failHisParams.put("acntNo", billingAcnt.getAcntNo());
            failHisParams.put("bankAcntNm", billingAcnt.getBankAcntNm());
            failHisParams.put("realChrgAmt", 0);
            failHisParams.put("procRstGbcd", PROC_RST_FAIL);
            failHisParams.put("errMsgCntn", e.getMessage());
            insertAutoChrgHis(failHisParams);

            String errCd = e instanceof AutoChargeException ? ((AutoChargeException) e).getErrCd() : "BILLING_FAILED";
            String message = String.format("자동충전 결제 실패 (acntSeq=%d) - %s", billingAcnt.getAcntSeq(), e.getMessage());
            throw new AutoChargeException(errCd, message, e);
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
        resVO.setMcustNo(billingAcnt.getMcustNo());
        resVO.setBillKey(billingAcnt.getBillKey());
        resVO.setPaymentKey(paymentKey);
        resVO.setOrderId(orderId);
        resVO.setStatus((String) tossPayment.get("status"));
        resVO.setMessage("자동충전 결제 요청 완료");

        logger.debug("requestAutoCharge end");
        return resVO;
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
            throw new IllegalStateException("자동충전 요청 정보가 없습니다.");
        }

        CustInfoVO custInfo = peaOtcDAO.selectCustInfo(charge.getMcustNo());
        if (custInfo == null) {
            logger.warn("존재하지 않는 고객 - mcustNo: {}", charge.getMcustNo());
            throw new IllegalStateException("존재하지 않는 고객입니다.");
        }
        charge.setCustomerEmail(custInfo.getEmailAddr());
        charge.setCustomerName(custInfo.getCustNm());
        charge.setOrderId(POS_ORDER_ID_PREFIX + reqVO.getStlmKey());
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
     *            procRstGbcd, errMsgCntn, errCd(선택, 없으면 실패 시 "TOSS_FAIL")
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
        hisParams.put("realChrgAmt", originalHis.getRealChrgAmt() == null ? 0 : originalHis.getRealChrgAmt());
        hisParams.put("procRstGbcd", PROC_RST_SUCCESS);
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
