package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.AutoChargeAmtType;
import hmmbl.pe.pea.vo.CustInfoVO;
import hmmbl.pe.pea.vo.PEAAutoChargeVO;
import hmmbl.pe.pea.vo.PEAAutoChargeReq;
import hmmbl.pe.pea.vo.PEAAutoChargeResVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import hmmbl.pe.pea.service.dao.PEAOtcDAO;
import hmmbl.pe.pea.exception.AutoChargeException;
import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.vo.PEAAutoChrgReqnHisVO;
import hmmbl.pe.pea.vo.PEARsvChrgReqDtlVO;
import hmmbl.pe.pea.vo.PEAPntAutoChrgHisVO;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class PEAAutoChargeServiceImplTest {

//    var clientKey = "test_ck_0RnYX2w532EAEjKnKGDK8NeyqApQ";
    // TOSS_SECRET_KEY=test_sk_Poxy1XQL8RJMRoaKLY5K87nO5WmI

    // var clientKey = "test_ck_oEjb0gm23PwN09yJm7Rg8pGwBJn5"; // 이전에 정상 동작 확인했던 clientKey
    // TOSS_SECRET_KEY=test_sk_eqRGgYO1r5jywQJZqn518QnN2Eya  // 이전에 정상 동작 확인했던 secretKey (테스트키, 서버 호출용 - 여기서 안 씀)

    // 토스 개발자센터 > API 키에서 확인한 테스트 시크릿 키
    private static final String TEST_SECRET_KEY = "test_sk_Poxy1XQL8RJMRoaKLY5K87nO5WmI";
//    private static final String TEST_SECRET_KEY = "test_sk_ex6BJGQOVDJgX2B0gmA58W4w2zNb";



    // 계좌 빌링키 발급 엔드포인트
    private static final String BILLING_ISSUE_URL =
            "https://api.tosspayments.com/v1/billing/authorizations/issue";

    // postJson()은 HttpServletRequest/DAO에 의존하지 않으므로 DAO 2개(peaAutoChargeDAO, peaOtcDAO) 모두 null로 넘겨도 된다.
    private final PEAAutoChargeServiceImpl service = new PEAAutoChargeServiceImpl(null, null);

    @Test
    void postJson_호출_확인() throws Exception {
        JSONObject body = new JSONObject();
        body.put("authKey", "test_authKey");
        body.put("customerKey", "test_customer_001");

        JSONObject response = service.postJson(BILLING_ISSUE_URL, TEST_SECRET_KEY, body);

        System.out.println("statusCode : " + response.get("statusCode"));
        System.out.println("response   : " + response.toJSONString());

        assertNotNull(response);
        assertNotNull(response.get("statusCode"));
    }

    // ===== calculateNextChrgDate =====
    // RSV_CHRG_PRID_GBCD: 01=매주, 02=매월 (2026-09 실데이터 확인, 기존 문서엔 반대로 잘못 적혀있었음)
    // RSV_CHRG_DLU_GBCD(매주 전용): 01=일, 02=월, 03=화, 04=수, 05=목, 06=금, 07=토
    // (일요일부터 시작하는 순서 - 2026-09 실데이터로 정정됨. ISO DayOfWeek 1=월~7=일과 순서가 다르므로 변환 필요)
    // 매월은 RSV_CHRG_DLU(1~31)만 사용, 일구분은 안 씀 (08 말일/09 직접입력 폐지, 2026-10-07).
    // 그 달에 없는 일자는 그 달 말일로 계산하고, 매월은 여러 건 등록 가능 (2026-10-08).
    // (docs/project/tables/CM_CD_MST.md, docs/project/공통코드.md 참조)

    private PEARsvChrgReqDtlVO rsvChrg(String pridGbcd, String dluGbcd, String dlu) {
        PEARsvChrgReqDtlVO vo = new PEARsvChrgReqDtlVO();
        vo.setRsvChrgPridGbcd(pridGbcd);
        vo.setRsvChrgDluGbcd(dluGbcd);
        vo.setRsvChrgDlu(dlu);
        return vo;
    }

    @Test
    void calculateNextChrgDate_매주_오늘이_대상요일아님() {
        // 2024-01-02는 화요일. 매주 월요일(02) 지정 → 다음 월요일은 2024-01-08
        LocalDate today = LocalDate.of(2024, 1, 2);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("01", "02", null), today);

        assertEquals(LocalDate.of(2024, 1, 8), result);
    }

    @Test
    void calculateNextChrgDate_매주_오늘이_대상요일임_다음주로_넘어감() {
        // 2024-01-01은 월요일. 오늘도 대상 요일이지만 "다음"이므로 오늘은 제외하고 다음주 월요일(01-08) 반환
        LocalDate today = LocalDate.of(2024, 1, 1);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("01", "02", null), today);

        assertEquals(LocalDate.of(2024, 1, 8), result);
    }

    @Test
    void calculateNextChrgDate_매주_일요일코드01() {
        // dluGbcd=01은 "일요일"이다(01=일이 시작). 2024-01-02(화)의 다음 일요일은 2024-01-07
        LocalDate today = LocalDate.of(2024, 1, 2);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("01", "01", null), today);

        assertEquals(LocalDate.of(2024, 1, 7), result);
    }

    @Test
    void calculateNextChrgDate_매월_이번달_지정일_남아있음() {
        // 15일 지정, 오늘(03-10)이 15일 이전이므로 이번달 15일 반환
        LocalDate today = LocalDate.of(2024, 3, 10);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", null, "15"), today);

        assertEquals(LocalDate.of(2024, 3, 15), result);
    }

    @Test
    void calculateNextChrgDate_매월_이번달_지정일_지남_다음달로_넘어감() {
        // 15일 지정, 오늘(03-20)이 이미 15일 지났으므로 다음달(04-15) 반환
        LocalDate today = LocalDate.of(2024, 3, 20);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", null, "15"), today);

        assertEquals(LocalDate.of(2024, 4, 15), result);
    }

    @Test
    void calculateNextChrgDate_매월_오늘이_지정일이면_다음달로_넘어감() {
        // "다음" 일정이므로 오늘은 제외 - 03-15 에 15일 지정이면 04-15
        LocalDate today = LocalDate.of(2024, 3, 15);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", null, "15"), today);

        assertEquals(LocalDate.of(2024, 4, 15), result);
    }

    @Test
    void calculateNextChrgDate_매월_31일_30일까지인_달은_말일로() {
        // 4월은 30일까지 - 31일 지정은 4월 30일
        LocalDate today = LocalDate.of(2024, 4, 10);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", null, "31"), today);

        assertEquals(LocalDate.of(2024, 4, 30), result);
    }

    @Test
    void calculateNextChrgDate_매월_2월_평년은_28일_윤년은_29일로() {
        assertEquals(LocalDate.of(2023, 2, 28),
                service.calculateNextChrgDate(rsvChrg("02", null, "31"), LocalDate.of(2023, 2, 1)));
        assertEquals(LocalDate.of(2024, 2, 29),
                service.calculateNextChrgDate(rsvChrg("02", null, "30"), LocalDate.of(2024, 2, 1)));
    }

    @Test
    void calculateNextChrgDate_매월_28일과_30일_두건은_2월에_같은날로_수렴() {
        // 매월은 여러 건 등록 가능 - 2월(평년)엔 28일/30일 건이 둘 다 28일로 계산됨(= 그날 2번 실행되는 게 정상)
        LocalDate today = LocalDate.of(2023, 2, 1);

        assertEquals(LocalDate.of(2023, 2, 28), service.calculateNextChrgDate(rsvChrg("02", null, "28"), today));
        assertEquals(LocalDate.of(2023, 2, 28), service.calculateNextChrgDate(rsvChrg("02", null, "30"), today));
    }

    @Test
    void calculateNextChrgDate_매월_오늘이_말일로_당겨진_날이면_다음달_원래일자로() {
        // 30일 지정, 오늘이 2월 말일(02-28)이면 이번달 일정은 끝났으므로 다음달은 03-30 (말일이 아니라 원래 일자)
        LocalDate today = LocalDate.of(2023, 2, 28);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", null, "30"), today);

        assertEquals(LocalDate.of(2023, 3, 30), result);
    }

    @Test
    void calculateNextChrgDate_매월_연말에서_다음해로_넘어감() {
        LocalDate today = LocalDate.of(2024, 12, 20);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", null, "5"), today);

        assertEquals(LocalDate.of(2025, 1, 5), result);
    }

    @Test
    void calculateNextChrgDate_매월은_일구분코드를_무시하고_충전일만_본다() {
        // 폐지된 코드(09)가 남아있는 기존 데이터여도 충전일(15)로 계산 - 배치(selectRsvChrgTargetBySchedule)와 동일 기준
        LocalDate today = LocalDate.of(2024, 3, 10);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", "09", "15"), today);

        assertEquals(LocalDate.of(2024, 3, 15), result);
    }

    @Test
    void calculateNextChrgDate_구분코드_null이면_null_반환() {
        LocalDate today = LocalDate.of(2024, 1, 1);

        assertNull(service.calculateNextChrgDate(rsvChrg(null, "01", null), today));
        assertNull(service.calculateNextChrgDate(rsvChrg("01", null, null), today));
    }

    @Test
    void calculateNextChrgDate_매주인데_dluGbcd가_말일이면_예외없이_null_반환() {
        // 잘못된 데이터(매주+말일 조합)로 인해 DayOfWeek.of(8) 같은 예외가 터지면 안 되고, null로 방어돼야 함
        LocalDate today = LocalDate.of(2024, 1, 1);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("01", "08", null), today);

        assertNull(result);
    }

    @Test
    void calculateNextChrgDate_매주인데_dluGbcd가_직접입력이면_예외없이_null_반환() {
        // DayOfWeek.of(9)도 마찬가지로 예외 없이 null 반환돼야 함
        LocalDate today = LocalDate.of(2024, 1, 1);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("01", "09", "15"), today);

        assertNull(result);
    }

    @Test
    void calculateNextChrgDate_매월인데_충전일이_숫자아니면_예외없이_null_반환() {
        LocalDate today = LocalDate.of(2024, 1, 1);

        assertNull(service.calculateNextChrgDate(rsvChrg("02", null, "말일아님"), today));
    }

    @Test
    void calculateNextChrgDate_매월인데_충전일이_없거나_범위밖이면_null_반환() {
        // 배치(selectRsvChrgTargetBySchedule)도 이런 행은 대상에서 빼고 [예약충전-무효조합] 로그로 남김
        LocalDate today = LocalDate.of(2024, 1, 1);

        assertNull(service.calculateNextChrgDate(rsvChrg("02", null, null), today));
        assertNull(service.calculateNextChrgDate(rsvChrg("02", "01", null), today));
        assertNull(service.calculateNextChrgDate(rsvChrg("02", null, "0"), today));
        assertNull(service.calculateNextChrgDate(rsvChrg("02", null, "32"), today));
    }

    // ===== validateRsvChrgReq (2026-10-07) =====
    // 금액부족(01): 기준금액 필수, 주기/요일/충전일 입력 불가
    // 지정일(02): 매주 → 요일 01~07 필수 + 충전일 불가 / 매월 → 충전일 1~31 필수 + 요일 불가

    private PEAAutoChargeReq.RsvChrgSet rsvReq(String mthd, String prid, String dluGbcd, String dlu) {
        PEAAutoChargeReq.RsvChrgSet req = new PEAAutoChargeReq.RsvChrgSet();
        req.setRsvChrgMthdGbcd(mthd);
        req.setRsvChrgPridGbcd(prid);
        req.setRsvChrgDluGbcd(dluGbcd);
        req.setRsvChrgDlu(dlu);
        req.setRsvBsicAmtGbcd("01");
        req.setRsvBsicAmt(10000);
        req.setRsvChrgAmt(30000);
        return req;
    }

    @Test
    void validateRsvChrgReq_정상값은_통과() {
        assertDoesNotThrow(() -> service.validateRsvChrgReq(rsvReq("02", "01", "03", null)));   // 매주 화요일
        assertDoesNotThrow(() -> service.validateRsvChrgReq(rsvReq("02", "02", null, "31")));   // 매월 31일
        assertDoesNotThrow(() -> service.validateRsvChrgReq(rsvReq("02", "02", "", "1")));      // 빈 문자열은 미입력 취급
        assertDoesNotThrow(() -> service.validateRsvChrgReq(rsvReq("01", null, null, null)));   // 금액부족
    }

    @Test
    void validateRsvChrgReq_충전방법_금액_오류() {
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq(null, "01", "03", null)));
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("03", "01", "03", null)));

        PEAAutoChargeReq.RsvChrgSet zeroAmt = rsvReq("02", "01", "03", null);
        zeroAmt.setRsvChrgAmt(0);
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(zeroAmt));
    }

    @Test
    void validateRsvChrgReq_금액부족_오류() {
        PEAAutoChargeReq.RsvChrgSet noBsicAmt = rsvReq("01", null, null, null);
        noBsicAmt.setRsvBsicAmt(null);
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(noBsicAmt));

        // 중복 비교가 기준금액구분(RSV_BSIC_AMT_GBCD)으로 이뤄지므로 금액부족엔 구분코드 필수
        PEAAutoChargeReq.RsvChrgSet noGbcd = rsvReq("01", null, null, null);
        noGbcd.setRsvBsicAmtGbcd("");
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(noGbcd));

        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("01", "01", "03", null)));
    }

    @Test
    void validateRsvChrgReq_지정일_주기_오류() {
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", null, "03", null)));
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "03", "03", null)));
    }

    @Test
    void validateRsvChrgReq_매주_오류() {
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "01", "03", "15"))); // 충전일 같이 옴
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "01", null, null))); // 요일 없음
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "01", "08", null))); // 폐지된 말일
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "01", "09", null))); // 폐지된 직접입력
    }

    @Test
    void validateRsvChrgReq_매월_오류() {
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "02", "08", "15"))); // 요일구분 같이 옴
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "02", null, null))); // 충전일 없음
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "02", null, "ab")));
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "02", null, "0")));
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "02", null, "32")));
    }

    // ===== selectAutoChrgTargetInfo (POS: 난수 결제KEY → mcustNo/충전금액 조회, 이름/이메일은 DB 조회해서 Charge 를 채움) =====

    private PEAAutoChargeReq.Charge stubCharge() {
        PEAAutoChargeReq.Charge c = new PEAAutoChargeReq.Charge();
        c.setMcustNo("TEST0001");   // 난수 결제KEY 로 조회된 값
        c.setChargeAmt(2000);
        return c;
    }

    private CustInfoVO stubCust() {
        CustInfoVO v = new CustInfoVO();
        v.setCustNm("테스트일");
        v.setEmailAddr("test0001@example.com");
        return v;
    }

    private PEAAutoChargeReq.ChargeRanNum ranNumReq(String mcustNo, String stlmKey) {
        PEAAutoChargeReq.ChargeRanNum req = new PEAAutoChargeReq.ChargeRanNum();
        req.setMcustNo(mcustNo);
        req.setStlmKey(stlmKey);
        return req;
    }

    /** 요청 이력 조회(PEAAutoChargeDAO)와 고객정보 조회(PEAOtcDAO)만 stub 으로 대체한 서비스. */
    private PEAAutoChargeServiceImpl posService(PEAAutoChargeReq.Charge dbRow, CustInfoVO cust) {
        PEAAutoChargeDAO dao = (PEAAutoChargeDAO) Proxy.newProxyInstance(
                PEAAutoChargeDAO.class.getClassLoader(), new Class<?>[]{PEAAutoChargeDAO.class},
                (proxy, method, args) -> "selectAutoChrgTargetInfo".equals(method.getName()) ? dbRow : null);
        PEAOtcDAO otcDao = (PEAOtcDAO) Proxy.newProxyInstance(
                PEAOtcDAO.class.getClassLoader(), new Class<?>[]{PEAOtcDAO.class},
                (proxy, method, args) -> "selectCustInfo".equals(method.getName()) ? cust : null);
        return new PEAAutoChargeServiceImpl(dao, otcDao);
    }

    @Test
    void selectAutoChrgTargetInfo_결제KEY로_조회한_mcustNo와_금액에_DB의_이름_이메일을_채움() throws Exception {
        PEAAutoChargeReq.Charge charge = posService(stubCharge(), stubCust())
                .selectAutoChrgTargetInfo(ranNumReq(null, "POSKEY00000000000001")); // 요청에 mcustNo 없어도 됨

        assertEquals("TEST0001", charge.getMcustNo());
        assertEquals(2000, charge.getChargeAmt());
        assertEquals("테스트일", charge.getCustomerName());
        assertEquals("test0001@example.com", charge.getCustomerEmail());
        assertNull(charge.getAcntSeq());                               // 계좌는 지정 안 함 → requestAutoCharge 가 1순위 사용
        assertEquals("POS_POSKEY00000000000001", charge.getOrderId()); // 결제KEY 로 orderId 고정(재호출 이중결제 방지)
        assertEquals("POSKEY00000000000001", charge.getStlmKey());     // 이후 requestAutoCharge 가 이 키로 난수 테이블 갱신
        assertEquals(AutoChargeAmtType.ROUND_UP_10K, charge.getChargeAmtType()); // POS 는 1만 원 단위 올림
    }

    @Test
    void selectAutoChrgTargetInfo_결제KEY에_해당하는_요청정보가_없으면_예외() {
        assertThrows(IllegalStateException.class,
                () -> posService(null, stubCust()).selectAutoChrgTargetInfo(ranNumReq("TEST0001", "NOPE")));
    }

    @Test
    void selectAutoChrgTargetInfo_고객정보가_없으면_중단() {
        assertThrows(IllegalStateException.class,
                () -> posService(stubCharge(), null).selectAutoChrgTargetInfo(ranNumReq(null, "POSKEY00000000000001")));
    }

    @Test
    void selectAutoChrgTargetInfo_결제KEY_없으면_예외() {
        PEAAutoChargeServiceImpl svc = posService(stubCharge(), stubCust());

        assertThrows(IllegalArgumentException.class, () -> svc.selectAutoChrgTargetInfo(null));
        assertThrows(IllegalArgumentException.class, () -> svc.selectAutoChrgTargetInfo(ranNumReq("TEST0001", null)));
        assertThrows(IllegalArgumentException.class, () -> svc.selectAutoChrgTargetInfo(ranNumReq("TEST0001", " ")));
    }

    // ===== requestAutoChargeWithRandomNum (서비스 일원화: 조회 → Charge 채우기 → requestAutoCharge 를 서비스가 이어서 처리) =====

    /** requestAutoCharge 호출만 가로채는 서비스 (실제 토스/NICE 호출 없이 "무엇을 넘겼는지"만 확인). */
    private PEAAutoChargeServiceImpl intercepting(PEAAutoChargeReq.Charge dbRow, CustInfoVO cust,
                                                  AtomicReference<PEAAutoChargeReq.Charge> called, PEAAutoChargeResVO result) {
        PEAAutoChargeDAO dao = (PEAAutoChargeDAO) Proxy.newProxyInstance(
                PEAAutoChargeDAO.class.getClassLoader(), new Class<?>[]{PEAAutoChargeDAO.class},
                (proxy, method, args) -> "selectAutoChrgTargetInfo".equals(method.getName()) ? dbRow : null);
        PEAOtcDAO otcDao = (PEAOtcDAO) Proxy.newProxyInstance(
                PEAOtcDAO.class.getClassLoader(), new Class<?>[]{PEAOtcDAO.class},
                (proxy, method, args) -> "selectCustInfo".equals(method.getName()) ? cust : null);
        return new PEAAutoChargeServiceImpl(dao, otcDao) {
            @Override
            public PEAAutoChargeResVO requestAutoCharge(PEAAutoChargeReq.Charge reqVO) {
                called.set(reqVO);
                return result;
            }
        };
    }

    @Test
    void requestAutoChargeWithRandomNum_조회한_Charge로_requestAutoCharge를_호출하고_결과를_그대로_돌려줌() throws Exception {
        AtomicReference<PEAAutoChargeReq.Charge> called = new AtomicReference<>();
        PEAAutoChargeResVO expected = new PEAAutoChargeResVO();

        PEAAutoChargeResVO actual = intercepting(stubCharge(), stubCust(), called, expected)
                .requestAutoChargeWithRandomNum(ranNumReq(null, "POSKEY00000000000001"));

        assertSame(expected, actual);
        PEAAutoChargeReq.Charge charge = called.get();
        assertNotNull(charge);
        assertEquals("TEST0001", charge.getMcustNo());
        assertEquals(2000, charge.getChargeAmt());
        assertEquals("테스트일", charge.getCustomerName());
        assertEquals("test0001@example.com", charge.getCustomerEmail());
        assertEquals("POS_POSKEY00000000000001", charge.getOrderId());
    }

    @Test
    void requestAutoChargeWithRandomNum_조회_실패면_결제를_호출하지_않고_예외() {
        AtomicReference<PEAAutoChargeReq.Charge> called = new AtomicReference<>();

        assertThrows(IllegalStateException.class, () -> intercepting(null, stubCust(), called, new PEAAutoChargeResVO())
                .requestAutoChargeWithRandomNum(ranNumReq(null, "NOPE")));
        assertThrows(IllegalStateException.class, () -> intercepting(stubCharge(), null, called, new PEAAutoChargeResVO())
                .requestAutoChargeWithRandomNum(ranNumReq(null, "POSKEY00000000000001")));
        assertThrows(IllegalArgumentException.class, () -> intercepting(stubCharge(), stubCust(), called, new PEAAutoChargeResVO())
                .requestAutoChargeWithRandomNum(ranNumReq(null, " ")));
        assertNull(called.get()); // 세 경우 모두 결제 호출 없음
    }

    // ===== Charge JSON: 이메일/이름/orderId 는 클라이언트가 보내도 받지 않음 (@JsonIgnore) =====

    @Test
    void Charge는_이메일_이름_orderId를_JSON으로_받지_않는다() throws Exception {
        String json = "{\"mcustNo\":\"TEST0001\",\"chargeAmt\":30000,"
                + "\"customerEmail\":\"hack@example.com\",\"customerName\":\"해커\",\"orderId\":\"HACK_ORDER_1\"}";

        PEAAutoChargeReq.Charge charge = new ObjectMapper().readValue(json, PEAAutoChargeReq.Charge.class);

        assertEquals("TEST0001", charge.getMcustNo());
        assertEquals(30000, charge.getChargeAmt());
        assertNull(charge.getCustomerEmail());
        assertNull(charge.getCustomerName());
        assertNull(charge.getOrderId());
    }

    // ===== 난수 결제KEY(POS) 요청의 결과를 난수 테이블에 한 번 남긴다 (requestAutoCharge) =====
    // 새 행을 쌓지 않고(취소 행/upsert 없음) 적립(10) 행을 갱신. 성공: 토스 직후 결제키 → 최종에 승인번호/실충전금액/0000. 실패: 예외 코드/메시지. stlmKey 없는 일반 요청은 갱신 안 함.

    /** 흐름 전체를 돌려볼 서비스. 토스 호출(postJson)·시크릿키·나이스를 가짜로 대체한다. */
    private static class Flow {
        final List<PEAAutoChrgReqnHisVO> updates = new ArrayList<>();
        final List<String> postedUrls = new ArrayList<>();
        int updateResult = 1;
        int tossStatus = 200;
        String autoChrgYn = "Y";                                 // 자동충전 설정 여부 (null = 신청 이력 없음)
        // 1/2순위 재시도용: 2순위 계좌(acntSeq 8, billkey-2) 추가 여부, 앞에서부터 이 횟수만큼 토스 결제를 실패시킴, 첫 호출을 통신 타임아웃으로 만들지
        boolean withSecondAcnt = false;
        int tossFailFirstCalls = 0;
        boolean tossTimeoutFirst = false;
        int tossCalls = 0;
        final List<String> notified = new ArrayList<>();         // 고객 실패 알림톡 대상(notifyAutoChargeFail 호출 토스 code)
        int tossCancelStatus = 200;
        String niceAprvlNo = "NICE-APRVL-0001";
        Integer avlbPnt = 500000;
        // 사용취소(40) 흐름용
        PEAAutoChargeReq.Cancel cancelTarget;                    // selectAutoChrgCancelTargetInfo 결과 (null=대상 없음)
        PEAPntAutoChrgHisVO originalHis;                         // 충전 이력(원 결제). null 이면 본인 결제 아님
        String niceCancelAprvlNo = "NICE-CANCEL-0001";           // null/빈 값 = 나이스 취소 실패
        boolean niceCancelThrows = false;
        String niceLedgNo = "LEDG-CHARGE-1";                     // 나이스 충전 keyMap 의 승인원장번호 (null=안 줌)
        String niceCancelLedgNo = "LEDG-CANCEL-1";               // 나이스 취소 keyMap 의 승인원장번호 (null=안 줌)
        String tossCancelCode = null;                            // 토스 취소 실패 응답의 code
        String cancelReason;                                     // 토스 취소 요청에 실린 사유
        final List<PEAPntAutoChrgHisVO> histories = new ArrayList<>();
        final List<String> niceCancelCalls = new ArrayList<>();

        PEAAutoChargeServiceImpl service() {
            PEAAutoChargeVO acnt = new PEAAutoChargeVO();
            acnt.setMcustNo("TEST0001");
            acnt.setAcntSeq(7);
            acnt.setBillKey("billkey-1");
            acnt.setCustKey("custkey-1");
            PEAAutoChargeVO acnt2 = new PEAAutoChargeVO();
            acnt2.setMcustNo("TEST0001");
            acnt2.setAcntSeq(8);
            acnt2.setBillKey("billkey-2");
            acnt2.setCustKey("custkey-1");
            PEAAutoChargeDAO dao = (PEAAutoChargeDAO) Proxy.newProxyInstance(
                    PEAAutoChargeDAO.class.getClassLoader(), new Class<?>[]{PEAAutoChargeDAO.class},
                    (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "selectBillingKey":
                                return withSecondAcnt ? java.util.Arrays.asList(acnt, acnt2) : Collections.singletonList(acnt);
                            case "selectAvlbPnt":
                                return avlbPnt;
                            case "selectAutoChrgReqDtl": {
                                if (autoChrgYn == null) {
                                    return null;                        // 자동충전 신청 이력 없음
                                }
                                hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO reqDtl = new hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO();
                                reqDtl.setAutoChrgYn(autoChrgYn);
                                return reqDtl;
                            }
                            case "selectAutoChrgCancelTargetInfo":
                                return cancelTarget;
                            case "selectPntAutoChrgHisByPaymentKey":
                                return originalHis;
                            case "insertPntAutoChrgHis":
                                histories.add((PEAPntAutoChrgHisVO) args[0]);
                                return null;
                            case "updateAutoChrgReqnHis": {
                                PEAAutoChrgReqnHisVO src = (PEAAutoChrgReqnHisVO) args[0];
                                PEAAutoChrgReqnHisVO copy = new PEAAutoChrgReqnHisVO();   // 호출 시점 값을 보존
                                copy.setStlmKey(src.getStlmKey()); copy.setMcustNo(src.getMcustNo()); copy.setTranTypeGbcd(src.getTranTypeGbcd());
                                copy.setRespCd(src.getRespCd()); copy.setRespMsg(src.getRespMsg());
                                copy.setAlcoTranId(src.getAlcoTranId()); copy.setAlcoChrgAprvlNo(src.getAlcoChrgAprvlNo()); copy.setRealChrgAmt(src.getRealChrgAmt());
                                updates.add(copy);
                                return updateResult;
                            }
                            default:
                                return null;   // insertPntAutoChrgHis 등 void
                        }
                    });
            return new PEAAutoChargeServiceImpl(dao, null) {
                @Override
                String getTossSecretKey() {
                    return "dummy-secret";
                }

                @Override
                JSONObject postJson(String urlStr, String secretKey, JSONObject requestBody) {
                    postedUrls.add(urlStr);
                    JSONObject res = new JSONObject();
                    if (urlStr.endsWith("/cancel")) {
                        cancelReason = (String) requestBody.get("cancelReason");
                        res.put("statusCode", tossCancelStatus);
                        res.put("status", "CANCELED");
                        res.put("message", "취소 거절");
                        if (tossCancelCode != null) {
                            res.put("code", tossCancelCode);
                        }
                        if (tossCancelStatus == 200) {
                            JSONArray cancels = new JSONArray();
                            JSONObject first = new JSONObject();
                            first.put("transactionKey", "TXKEY-CANCEL-1");
                            cancels.add(first);
                            res.put("cancels", cancels);
                        }
                        return res;
                    }
                    tossCalls++;
                    if (tossTimeoutFirst && tossCalls == 1) {
                        throw new AutoChargeException("CONN_ERROR", "토스 서버와 통신 중 오류가 발생했습니다.");
                    }
                    int status = tossCalls <= tossFailFirstCalls ? 400 : tossStatus;
                    res.put("statusCode", status);
                    if (status == 200) {
                        res.put("paymentKey", "PAYKEY-TEST-1");
                        res.put("orderId", requestBody.get("orderId"));
                        res.put("totalAmount", requestBody.get("amount"));
                        res.put("status", "DONE");
                    } else {
                        res.put("message", "토스 거절");
                    }
                    return res;
                }

                @Override
                void notifyAutoChargeFail(String mcustNo, int chargeAmt, String tossCode) {
                    notified.add(tossCode);
                }

                @Override
                String requestNiceCharge(String mcustNo, int chargeAmt, java.util.Map<String, Object> keyMap) {
                    if (niceLedgNo != null) {
                        keyMap.put(KEY_APRVL_LEDG_NO, niceLedgNo);
                    }
                    return niceAprvlNo;
                }

                @Override
                String requestNiceCancel(String mcustNo, String alcoChrgAprvlNo, int cancelAmt, java.util.Map<String, Object> keyMap) {
                    niceCancelCalls.add(mcustNo + "/" + alcoChrgAprvlNo + "/" + cancelAmt);
                    if (niceCancelLedgNo != null) {
                        keyMap.put(KEY_APRVL_LEDG_NO, niceCancelLedgNo);
                    }
                    if (niceCancelThrows) {
                        throw new IllegalStateException("나이스 통신 오류");
                    }
                    return niceCancelAprvlNo;
                }
            };
        }
    }

    private PEAAutoChargeReq.Charge posCharge(String stlmKey) {
        PEAAutoChargeReq.Charge c = new PEAAutoChargeReq.Charge();
        c.setMcustNo("TEST0001");
        c.setChargeAmt(2000);        // 1만원 단위 올림 → 10000
        c.setChargeAmtType(AutoChargeAmtType.ROUND_UP_10K);   // POS 경로가 selectAutoChrgTargetInfo 에서 채우는 값
        c.setStlmKey(stlmKey);
        c.setOrderId(stlmKey == null ? null : "POS_" + stlmKey);
        return c;
    }

    @Test
    void 난수요청_성공이면_토스결제키_먼저_저장하고_최종에_승인번호_실충전금액_0000_기록() throws Exception {
        Flow f = new Flow();

        f.service().requestAutoCharge(posCharge("KEY1"));

        assertEquals(2, f.updates.size());                         // 새 행은 없고, 같은 적립 행을 두 번 갱신
        PEAAutoChrgReqnHisVO toss = f.updates.get(0);
        assertEquals("KEY1", toss.getStlmKey());
        assertEquals("TEST0001", toss.getMcustNo());
        assertEquals("10", toss.getTranTypeGbcd());                // 적립(10) 행
        assertEquals("PAYKEY-TEST-1", toss.getAlcoTranId());      // 토스 paymentKey → ALCO_TRAN_ID
        assertNull(toss.getRespCd());                              // 아직 최종 아님 → RESP_CD 는 비워 둠(가드용)
        assertNull(toss.getRealChrgAmt());

        PEAAutoChrgReqnHisVO fin = f.updates.get(1);
        assertEquals("10", fin.getTranTypeGbcd());
        assertEquals("0000", fin.getRespCd());
        assertNotNull(fin.getRespMsg());
        assertEquals("NICE-APRVL-0001", fin.getAlcoChrgAprvlNo()); // 나이스 승인번호 → ALCO_CHRG_APRVL_NO
        assertEquals(10000, fin.getRealChrgAmt());                 // 요청 2000 → 1만원 단위 올림 후 실제 충전금액
    }

    @Test
    void 난수요청_토스_실패면_예외_코드가_응답코드() {
        Flow f = new Flow();
        f.tossStatus = 400;

        assertThrows(AutoChargeException.class, () -> f.service().requestAutoCharge(posCharge("KEY2")));

        assertEquals(1, f.updates.size());                         // 토스 결제키 저장 없음, 실패 결과만
        PEAAutoChrgReqnHisVO fin = f.updates.get(0);
        assertEquals("BILLING_FAILED", fin.getRespCd());           // AutoChargeException.errCd 그대로
        assertNull(fin.getAlcoTranId());
        assertEquals("10", fin.getTranTypeGbcd());
        assertTrue(fin.getRespMsg().contains("자동충전 결제 실패"));
    }

    // ===== 자동충전 설정(AUTO_CHRG_YN) 확인 =====

    @Test
    void 자동충전이_N이면_결제하지_않고_막는다() {
        Flow f = new Flow();
        f.autoChrgYn = "N";

        AutoChargeException e = assertThrows(AutoChargeException.class, () -> f.service().requestAutoCharge(posCharge("KEY-OFF")));

        assertEquals("AUTO_CHRG_OFF", e.getErrCd());
        assertEquals(0, f.tossCalls);                              // 토스 호출 없음
        assertTrue(f.histories.isEmpty());                         // 결제 시도가 아니라 이력도 없음
        assertEquals("AUTO_CHRG_OFF", f.updates.get(0).getRespCd());   // 난수 결제KEY 요청이면 실패 코드를 남긴다
    }

    @Test
    void 자동충전_신청_이력이_없어도_막는다() {
        Flow f = new Flow();
        f.autoChrgYn = null;

        assertThrows(AutoChargeException.class, () -> f.service().requestAutoCharge(posCharge("KEY-NONE")));

        assertEquals(0, f.tossCalls);
    }

    // ===== 1순위 결제 실패 → 2순위 재시도 =====

    @Test
    void 일순위_결제가_실패하면_이순위로_한번_더_결제한다() throws Exception {
        Flow f = new Flow();
        f.withSecondAcnt = true;
        f.tossFailFirstCalls = 1;

        PEAAutoChargeResVO res = f.service().requestAutoCharge(posCharge("KEY-P2"));

        assertEquals("PAYKEY-TEST-1", res.getPaymentKey());
        assertEquals(2, f.tossCalls);
        assertTrue(f.postedUrls.get(0).endsWith("billkey-1"));     // 1순위로 먼저
        assertTrue(f.postedUrls.get(1).endsWith("billkey-2"));     // 실패하면 2순위로
        assertEquals(2, f.histories.size());
        assertEquals(Integer.valueOf(7), f.histories.get(0).getAcntSeq());
        assertEquals("02", f.histories.get(0).getProcRstGbcd());   // 1순위 실패 이력
        assertEquals(Integer.valueOf(8), f.histories.get(1).getAcntSeq());
        assertEquals("01", f.histories.get(1).getProcRstGbcd());   // 2순위 성공 이력
        assertTrue(f.notified.isEmpty());                          // 2순위로 성공했으니 실패 알림톡은 없음
        assertEquals("0000", f.updates.get(f.updates.size() - 1).getRespCd());
    }

    @Test
    void 일순위가_성공하면_이순위는_시도하지_않는다() throws Exception {
        Flow f = new Flow();
        f.withSecondAcnt = true;

        f.service().requestAutoCharge(posCharge("KEY-P1"));

        assertEquals(1, f.tossCalls);
        assertTrue(f.postedUrls.get(0).endsWith("billkey-1"));
    }

    @Test
    void 일순위_이순위_모두_실패하면_두번_시도하고_마지막_실패를_던진다() {
        Flow f = new Flow();
        f.withSecondAcnt = true;
        f.tossFailFirstCalls = 2;

        AutoChargeException e = assertThrows(AutoChargeException.class, () -> f.service().requestAutoCharge(posCharge("KEY-P3")));

        assertEquals(2, f.tossCalls);                              // 결제는 최대 2번
        assertTrue(e.getMessage().contains("acntSeq=8"));          // 마지막(2순위) 실패
        assertEquals(2, f.histories.size());                       // 계좌별 실패 이력
        assertEquals(Integer.valueOf(7), f.histories.get(0).getAcntSeq());
        assertEquals(Integer.valueOf(8), f.histories.get(1).getAcntSeq());
        assertEquals(1, f.notified.size());                        // 알림톡은 최종 실패 때 1번만
        assertEquals(1, f.updates.size());                         // 난수 테이블 실패 결과도 최종 1번
    }

    @Test
    void 일순위가_통신_타임아웃이면_이중결제를_막으려고_이순위로_넘어가지_않는다() {
        Flow f = new Flow();
        f.withSecondAcnt = true;
        f.tossTimeoutFirst = true;

        assertThrows(AutoChargeException.class, () -> f.service().requestAutoCharge(posCharge("KEY-P4")));

        assertEquals(1, f.tossCalls);
    }

    @Test
    void 계좌순번을_지정한_요청은_그_계좌_한번만_시도한다() {
        Flow f = new Flow();                                       // selectBillingKey 가 1건만 돌려주는 경우(acntSeq 지정과 같음)
        f.tossFailFirstCalls = 1;

        assertThrows(AutoChargeException.class, () -> f.service().requestAutoCharge(posCharge("KEY-P5")));

        assertEquals(1, f.tossCalls);
    }

    @Test
    void 난수요청_나이스_실패면_토스취소하고_NICE_FAIL을_기록() {
        Flow f = new Flow();
        f.niceAprvlNo = null;

        assertThrows(AutoChargeException.class, () -> f.service().requestAutoCharge(posCharge("KEY3")));

        assertEquals(2, f.updates.size());                         // 취소 행(20)은 쌓지 않는다: 토스 결제키 저장 + 최종 실패
        assertEquals("PAYKEY-TEST-1", f.updates.get(0).getAlcoTranId());   // 토스 키는 남아 있음(추적용)
        assertEquals("NICE_FAIL", f.updates.get(1).getRespCd());
        assertEquals("10", f.updates.get(1).getTranTypeGbcd());
        assertNull(f.updates.get(1).getAlcoChrgAprvlNo());         // 실패에는 승인번호/금액 없음
        assertNull(f.updates.get(1).getRealChrgAmt());
        assertTrue(f.postedUrls.stream().anyMatch(u -> u.endsWith("/cancel")));   // 토스 결제 자동 취소는 그대로 호출
    }

    @Test
    void 난수요청_나이스_실패인데_토스_취소도_실패하면_메시지에_취소_실패가_담긴다() {
        Flow f = new Flow();
        f.niceAprvlNo = null;
        f.tossCancelStatus = 500;

        assertThrows(AutoChargeException.class, () -> f.service().requestAutoCharge(posCharge("KEY4")));

        assertEquals("NICE_FAIL", f.updates.get(1).getRespCd());
        assertTrue(f.updates.get(1).getRespMsg().contains("토스 결제 취소도 실패"));
    }

    @Test
    void 난수요청_결제_전_검증_실패도_기록되고_코드없는_예외는_9999() {
        Flow f = new Flow();
        f.avlbPnt = 0;   // 최대충전가능금액 0 → 충전 불가(IllegalArgumentException)

        assertThrows(IllegalArgumentException.class, () -> f.service().requestAutoCharge(posCharge("KEY5")));

        assertEquals(1, f.updates.size());
        assertEquals("9999", f.updates.get(0).getRespCd());
        assertTrue(f.postedUrls.isEmpty());                         // 토스는 호출되지도 않음
    }

    @Test
    void 일반요청_stlmKey_없으면_난수테이블을_갱신하지_않는다() throws Exception {
        Flow f = new Flow();

        f.service().requestAutoCharge(posCharge(null));

        assertTrue(f.updates.isEmpty());
    }

    @Test
    void 난수테이블_갱신이_0건이어도_결제_결과는_그대로_반환() throws Exception {
        Flow f = new Flow();
        f.updateResult = 0;   // 이미 결과가 기록된 키 등

        PEAAutoChargeResVO res = f.service().requestAutoCharge(posCharge("KEY6"));

        assertEquals("PAYKEY-TEST-1", res.getPaymentKey());          // 결제 성공은 되돌리지 않음(로그만)
    }

    // ===== 금액 산정 방식: /autoCharge = EXACT(요청금액 그대로, 1,000원 단위 서버 검증) / /autoChargePos = ROUND_UP_10K =====

    private PEAAutoChargeReq.Charge generalCharge(int chargeAmt) {
        PEAAutoChargeReq.Charge c = new PEAAutoChargeReq.Charge();   // chargeAmtType 기본값 = EXACT
        c.setMcustNo("TEST0001");
        c.setChargeAmt(chargeAmt);
        return c;
    }

    @Test
    void 일반요청은_기본이_EXACT이고_클라이언트_JSON으로_방식을_바꿀_수_없다() throws Exception {
        PEAAutoChargeReq.Charge charge = new ObjectMapper().readValue(
                "{\"mcustNo\":\"TEST0001\",\"chargeAmt\":3000,\"chargeAmtType\":\"ROUND_UP_10K\"}", PEAAutoChargeReq.Charge.class);

        assertEquals(AutoChargeAmtType.EXACT, charge.getChargeAmtType());   // @JsonIgnore - 올림 방식은 서버만 정한다
    }

    @Test
    void 일반요청_EXACT_요청금액_그대로_충전한다() throws Exception {
        Flow f = new Flow();

        PEAAutoChargeResVO res = f.service().requestAutoCharge(generalCharge(3000));   // 1만원 단위로 올리지 않음

        assertEquals(3000, f.histories.get(0).getRealChrgAmt());
        assertEquals("PAYKEY-TEST-1", res.getPaymentKey());
    }

    @Test
    void 일반요청_EXACT_1000원_단위가_아니면_토스를_호출하지_않고_예외() {
        Flow f = new Flow();

        assertThrows(IllegalArgumentException.class, () -> f.service().requestAutoCharge(generalCharge(1500)));
        assertThrows(IllegalArgumentException.class, () -> f.service().requestAutoCharge(generalCharge(500)));
        assertThrows(IllegalArgumentException.class, () -> f.service().requestAutoCharge(generalCharge(0)));
        assertThrows(IllegalArgumentException.class, () -> f.service().requestAutoCharge(generalCharge(-1000)));
        assertTrue(f.postedUrls.isEmpty());
    }

    @Test
    void 일반요청_EXACT_최대충전가능금액을_넘으면_한도에_맞추지_않고_예외() {
        Flow f = new Flow();
        f.avlbPnt = 5000;

        assertThrows(IllegalArgumentException.class, () -> f.service().requestAutoCharge(generalCharge(6000)));
        assertTrue(f.postedUrls.isEmpty());
        assertDoesNotThrow(() -> f.service().requestAutoCharge(generalCharge(5000)));   // 딱 맞으면 충전
    }

    // ===== truncateBytes: 컬럼이 BYTE 크기라 한글은 글자 수가 아니라 바이트 기준으로 자른다 =====

    @Test
    void truncateBytes_바이트_기준으로_자르고_글자_중간은_자르지_않는다() {
        String ko = "가나다라마";   // 한글 5자 = 15바이트
        assertEquals("가나다라마", PEAAutoChargeServiceImpl.truncateBytes(ko, 15));
        assertEquals("가나다", PEAAutoChargeServiceImpl.truncateBytes(ko, 10));   // 10바이트 → 3글자(9바이트)
        assertEquals("가나", PEAAutoChargeServiceImpl.truncateBytes(ko, 6));
        assertEquals("", PEAAutoChargeServiceImpl.truncateBytes(ko, 2));
        assertEquals("abc", PEAAutoChargeServiceImpl.truncateBytes("abcdef", 3));
        assertNull(PEAAutoChargeServiceImpl.truncateBytes(null, 10));

        String longKo = new String(new char[200]).replace('\0', '가');   // 600바이트
        assertTrue(PEAAutoChargeServiceImpl.truncateBytes(longKo, 300).getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 300);
    }

    // ===== POS 사용취소(40): 결제KEY 로 원 충전을 찾아 토스 → 나이스 순으로 취소하고 사용취소(40) 행에 결과를 남긴다 =====

    private PEAAutoChargeReq.Cancel posCancelTarget() {
        PEAAutoChargeReq.Cancel c = new PEAAutoChargeReq.Cancel();
        c.setMcustNo("TEST0001");
        c.setPaymentKey("PAYKEY-TEST-1");
        c.setAlcoChrgAprvlNo("NICE-APRVL-0001");
        return c;
    }

    private PEAPntAutoChrgHisVO originalHis() {
        PEAPntAutoChrgHisVO h = new PEAPntAutoChrgHisVO();
        h.setMcustNo("TEST0001");
        h.setPaymentKey("PAYKEY-TEST-1");
        h.setOrderId("POS_KEY1");
        h.setRealChrgAmt(10000);
        h.setAcntSeq(7);
        return h;
    }

    private PEAAutoChargeReq.CancelRanNum cancelRanNum(String stlmKey) {
        PEAAutoChargeReq.CancelRanNum r = new PEAAutoChargeReq.CancelRanNum();
        r.setStlmKey(stlmKey);
        return r;
    }

    @Test
    void POS취소_성공이면_토스취소키_먼저_저장하고_최종에_나이스취소승인번호_취소금액_0000_기록() throws Exception {
        Flow f = new Flow();
        f.cancelTarget = posCancelTarget();
        f.originalHis = originalHis();

        PEAAutoChargeResVO res = f.service().cancelAutoChargeWithRandomNum(cancelRanNum("KEY1"));

        assertEquals("CANCELED", res.getStatus());
        assertEquals(2, f.updates.size());
        PEAAutoChrgReqnHisVO toss = f.updates.get(0);
        assertEquals("KEY1", toss.getStlmKey());
        assertEquals("40", toss.getTranTypeGbcd());                // 사용취소(40) 행
        assertEquals("TXKEY-CANCEL-1", toss.getAlcoTranId());      // paymentKey 가 아니라 취소 건 transactionKey
        assertNull(toss.getRespCd());
        PEAAutoChrgReqnHisVO fin = f.updates.get(1);
        assertEquals("40", fin.getTranTypeGbcd());
        assertEquals("0000", fin.getRespCd());
        assertEquals("NICE-CANCEL-0001", fin.getAlcoChrgAprvlNo());
        assertEquals(10000, fin.getRealChrgAmt());
        assertEquals(1, f.niceCancelCalls.size());
        assertEquals("TEST0001/NICE-APRVL-0001/10000", f.niceCancelCalls.get(0));   // 원 충전 승인번호로 나이스 취소
        assertEquals("20", f.histories.get(0).getTranTypeGbcd());  // 충전 이력에는 적립취소(20) 성공
        assertEquals("01", f.histories.get(0).getProcRstGbcd());
    }

    @Test
    void POS취소_취소사유가_없으면_기본사유를_쓰고_있으면_그대로_쓴다() throws Exception {
        Flow f = new Flow();
        f.cancelTarget = posCancelTarget();
        f.originalHis = originalHis();
        f.service().cancelAutoChargeWithRandomNum(cancelRanNum("KEY1"));
        assertEquals("POS 사용취소", f.cancelReason);

        Flow g = new Flow();
        g.cancelTarget = posCancelTarget();
        g.originalHis = originalHis();
        PEAAutoChargeReq.CancelRanNum req = cancelRanNum("KEY1");
        req.setCancelReason("고객 변심");
        g.service().cancelAutoChargeWithRandomNum(req);
        assertEquals("고객 변심", g.cancelReason);
    }

    @Test
    void POS취소_토스_취소_실패면_토스코드가_응답코드고_나이스는_호출하지_않는다() {
        Flow f = new Flow();
        f.cancelTarget = posCancelTarget();
        f.originalHis = originalHis();
        f.tossCancelStatus = 400;
        f.tossCancelCode = "ALREADY_CANCELED_PAYMENT";

        assertThrows(AutoChargeException.class, () -> f.service().cancelAutoChargeWithRandomNum(cancelRanNum("KEY1")));

        assertEquals(1, f.updates.size());
        assertEquals("ALREADY_CANCELED_PAYMENT", f.updates.get(0).getRespCd());
        assertEquals("40", f.updates.get(0).getTranTypeGbcd());
        assertNull(f.updates.get(0).getAlcoTranId());
        assertTrue(f.niceCancelCalls.isEmpty());
        assertEquals("02", f.histories.get(0).getProcRstGbcd());   // 충전 이력에는 실패로 남김
    }

    @Test
    void POS취소_나이스_취소_실패면_NICE_CANCEL_FAIL이고_토스취소키는_남는다() {
        Flow f = new Flow();
        f.cancelTarget = posCancelTarget();
        f.originalHis = originalHis();
        f.niceCancelAprvlNo = null;

        AutoChargeException e = assertThrows(AutoChargeException.class,
                () -> f.service().cancelAutoChargeWithRandomNum(cancelRanNum("KEY1")));

        assertEquals("NICE_CANCEL_FAIL", e.getErrCd());
        assertEquals(2, f.updates.size());
        assertEquals("TXKEY-CANCEL-1", f.updates.get(0).getAlcoTranId());   // 토스는 취소됐으니 추적용으로 남음
        assertEquals("NICE_CANCEL_FAIL", f.updates.get(1).getRespCd());
        assertTrue(f.updates.get(1).getRespMsg().contains("토스 결제 취소 완료 후"));
        assertNull(f.updates.get(1).getAlcoChrgAprvlNo());
        assertEquals("02", f.histories.get(0).getProcRstGbcd());
    }

    @Test
    void POS취소_나이스가_예외를_던져도_NICE_CANCEL_FAIL로_기록된다() {
        Flow f = new Flow();
        f.cancelTarget = posCancelTarget();
        f.originalHis = originalHis();
        f.niceCancelThrows = true;

        assertThrows(AutoChargeException.class, () -> f.service().cancelAutoChargeWithRandomNum(cancelRanNum("KEY1")));

        assertEquals("NICE_CANCEL_FAIL", f.updates.get(1).getRespCd());
        assertTrue(f.updates.get(1).getRespMsg().contains("나이스 통신 오류"));
    }

    @Test
    void POS취소_대상이_없으면_난수테이블을_갱신하지_않고_중단한다() {
        Flow f = new Flow();   // cancelTarget = null

        assertThrows(IllegalStateException.class, () -> f.service().cancelAutoChargeWithRandomNum(cancelRanNum("KEY1")));
        assertThrows(IllegalArgumentException.class, () -> f.service().cancelAutoChargeWithRandomNum(cancelRanNum(" ")));

        assertTrue(f.updates.isEmpty());
        assertTrue(f.postedUrls.isEmpty());
    }

    @Test
    void 직접_취소_API는_난수테이블을_건드리지_않고_나이스취소도_호출하지_않는다() throws Exception {
        Flow f = new Flow();
        f.originalHis = originalHis();
        PEAAutoChargeReq.Cancel direct = new PEAAutoChargeReq.Cancel();
        direct.setMcustNo("TEST0001");
        direct.setPaymentKey("PAYKEY-TEST-1");
        direct.setPayMethod("BILL_AUTO");

        f.service().cancelAutoCharge(direct);
        assertTrue(f.updates.isEmpty());
        assertTrue(f.niceCancelCalls.isEmpty());
        assertEquals(1, f.postedUrls.size());                      // 토스 취소만

        Flow g = new Flow();   // 실패해도 마찬가지
        g.originalHis = originalHis();
        g.tossCancelStatus = 500;
        assertThrows(AutoChargeException.class, () -> g.service().cancelAutoCharge(direct));
        assertTrue(g.updates.isEmpty());
    }

    @Test
    void Cancel의_stlmKey_나이스승인번호는_JSON으로_받지_않는다() throws Exception {
        String json = "{\"mcustNo\":\"TEST0001\",\"paymentKey\":\"PK\",\"stlmKey\":\"HACK\",\"alcoChrgAprvlNo\":\"HACK\"}";

        PEAAutoChargeReq.Cancel cancel = new ObjectMapper().readValue(json, PEAAutoChargeReq.Cancel.class);

        assertEquals("PK", cancel.getPaymentKey());
        assertNull(cancel.getStlmKey());
        assertNull(cancel.getAlcoChrgAprvlNo());
    }

    // ===== 승인원장번호(APRVL_LEDG_NO): 나이스 충전/취소가 keyMap 에 담아 준 값을 이력(AP_CUST_PNT_AUTO_CHRG_HIS)에 저장 =====

    @Test
    void 충전_성공이면_나이스_keyMap의_승인원장번호가_충전이력에_저장된다() throws Exception {
        Flow f = new Flow();

        f.service().requestAutoCharge(posCharge("KEY1"));

        assertEquals(1, f.histories.size());
        assertEquals("10", f.histories.get(0).getTranTypeGbcd());
        assertEquals("01", f.histories.get(0).getProcRstGbcd());
        assertEquals("LEDG-CHARGE-1", f.histories.get(0).getAprvlLedgNo());
    }

    @Test
    void 충전_나이스_실패여도_keyMap에_담긴_승인원장번호는_실패이력에_남는다() {
        Flow f = new Flow();
        f.niceAprvlNo = null;

        assertThrows(AutoChargeException.class, () -> f.service().requestAutoCharge(posCharge("KEY1")));

        assertEquals("02", f.histories.get(0).getProcRstGbcd());
        assertEquals("LEDG-CHARGE-1", f.histories.get(0).getAprvlLedgNo());
    }

    @Test
    void 충전_나이스가_승인원장번호를_안주면_null로_저장() throws Exception {
        Flow f = new Flow();
        f.niceLedgNo = null;

        f.service().requestAutoCharge(posCharge("KEY1"));

        assertNull(f.histories.get(0).getAprvlLedgNo());
    }

    @Test
    void 충전_토스_실패면_나이스를_안탔으니_승인원장번호는_null() {
        Flow f = new Flow();
        f.tossStatus = 400;

        assertThrows(AutoChargeException.class, () -> f.service().requestAutoCharge(posCharge("KEY1")));

        assertNull(f.histories.get(0).getAprvlLedgNo());
    }

    @Test
    void POS취소_성공이면_나이스_취소_keyMap의_승인원장번호가_취소이력에_저장된다() throws Exception {
        Flow f = new Flow();
        f.cancelTarget = posCancelTarget();
        f.originalHis = originalHis();

        f.service().cancelAutoChargeWithRandomNum(cancelRanNum("KEY1"));

        assertEquals("20", f.histories.get(0).getTranTypeGbcd());
        assertEquals("LEDG-CANCEL-1", f.histories.get(0).getAprvlLedgNo());   // 충전 때 값(LEDG-CHARGE-1)이 아니라 취소 건 값
    }

    @Test
    void POS취소_나이스_취소_실패여도_keyMap의_승인원장번호는_실패이력에_남는다() {
        Flow f = new Flow();
        f.cancelTarget = posCancelTarget();
        f.originalHis = originalHis();
        f.niceCancelAprvlNo = null;

        assertThrows(AutoChargeException.class, () -> f.service().cancelAutoChargeWithRandomNum(cancelRanNum("KEY1")));

        assertEquals("02", f.histories.get(0).getProcRstGbcd());
        assertEquals("LEDG-CANCEL-1", f.histories.get(0).getAprvlLedgNo());
    }

    @Test
    void 직접_취소_API는_나이스를_안타므로_승인원장번호는_null() throws Exception {
        Flow f = new Flow();
        f.originalHis = originalHis();
        PEAAutoChargeReq.Cancel cancel = new PEAAutoChargeReq.Cancel();
        cancel.setMcustNo("TEST0001");
        cancel.setPaymentKey("PAYKEY-TEST-1");
        cancel.setPayMethod("TRANSFER");

        f.service().cancelAutoCharge(cancel);

        assertEquals("20", f.histories.get(0).getTranTypeGbcd());
        assertNull(f.histories.get(0).getAprvlLedgNo());
    }
}
