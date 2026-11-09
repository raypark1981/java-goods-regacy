# AP_AUTO_CHRG_REQN_HIS (자동충전요청이력, 난수 결제KEY 테이블)

> **테이블명 해석**: `AP`(승인) + `AUTO`(자동) + `CHRG`(충전) + `REQN`(요청) + `HIS`(이력)
> **출처**: 사용자가 보여준 DB 클라이언트 캡처(2026-10-21, 14개 컬럼). 캡처는 초안이라 확정 구조가 아닐 수 있고, PK는 안 보여서 추정이다. 결제(10)와 사용취소(40)가 **같은 `STLM_KEY`** 로 들어오므로 **`(STLM_KEY, TRAN_TYPE_GBCD)` 복합**으로 가정(2026-10-23, 로컬 PK 변경). 각 행은 Java 가 새로 쌓지 않고 C 가 만든 행에 결과만 갱신한다.
> **업무**: AP (승인) / PE (선불충전)
> **용도**: POS 결제 중 포인트가 부족할 때 **C 승인 서버(Tmax)가 난수 결제KEY 행을 만들고** `autoChargePos` API 를 호출하면, Java 가 그 키로 충전금액을 조회해 자동충전을 하고 **같은 행에 결과를 남긴다**(새 행을 쌓지 않음). C 는 이 행의 `RESP_CD` 로 결제 성공 여부를 확인한다. 호출자가 금액을 임의로 못 넘기게(DB 값만 신뢰) 하는 용도.

## 컬럼 정의

| 순번 | 컬럼명 | 설명 | Type | Nullable | 누가 채우나 / 비고 |
|------|--------|------|------|----------|------|
| 1 | STLM_KEY | 결제KEY | VARCHAR2(20) | N | C 가 생성한 난수. 토스 orderId(`POS_` + 결제KEY)로도 쓰여 재호출 이중결제 방지 |
| 2 | MCUST_NO | 통합고객번호 | VARCHAR2(10) | N | C |
| 3 | TRAN_TYPE_GBCD | 거래유형구분코드 | VARCHAR2(2) | N | C. **10(적립)** 행만 충전 대상이고 결과 갱신도 10 행에만 한다 |
| 4 | REAL_CHRG_AMT | 실충전금액 | NUMBER | Y | C 가 충전 요청 금액으로 넣고, Java 가 **최종 성공 시 실제 충전금액**(1만원 단위 올림/한도 반영)으로 갱신. 실패 시에는 건드리지 않음 |
| 5 | ALCO_TRAN_ID | 제휴사거래ID | VARCHAR2(100) | Y | **Java 가 갱신** — 토스 paymentKey (토스 승인 직후 먼저 저장) |
| 6 | ALCO_CHRG_APRVL_NO | 제휴사충전승인번호 | VARCHAR2(30) | Y | **Java 가 갱신** — 나이스 충전 승인번호 (최종 성공 시) |
| 7 | RESP_CD | 응답코드 | VARCHAR2(200) | Y | **Java 가 갱신** — 성공 `0000`, 실패는 던진 예외의 코드(`AutoChargeException.errCd`), 코드 없는 예외는 `9999`. 비어 있으면(NULL) 아직 처리 전 |
| 8 | RESP_MSG | 응답메시지 | VARCHAR2(510) | Y | **Java 가 갱신** |
| 9~14 | RGST_ID / RGST_IP / REG_DTM / CHGP_ID / CHGP_IP / CHG_DTM | 등록·변경 정보 | | N | C 가 최초 등록, Java 는 결과 갱신 시 `CHG_DTM`(+`CHGP_ID`) |

> 문자열 컬럼은 `BYTE` 크기라 한글은 3바이트다. Java 는 **응답코드/응답메시지만** 저장 전에 UTF-8 바이트 기준으로 잘라서 넣는다(`truncateBytes`). 결제키/승인번호는 ID 라 자르지 않는다(컬럼보다 길면 DB 오류가 나고 로그에 값이 남는다).

## CREATE TABLE (로컬 스켈레톤 DB용)

```sql
CREATE TABLE AP_AUTO_CHRG_REQN_HIS (
    STLM_KEY            VARCHAR2(20)  NOT NULL,  -- 결제KEY (난수)
    MCUST_NO            VARCHAR2(10)  NOT NULL,  -- 통합고객번호
    TRAN_TYPE_GBCD      VARCHAR2(2)   NOT NULL,  -- 거래유형구분코드 (10=적립, 40=사용취소)
    REAL_CHRG_AMT       NUMBER        NULL,      -- 실충전금액
    ALCO_TRAN_ID        VARCHAR2(100) NULL,      -- 제휴사거래ID (토스 paymentKey, 40 행은 취소 건 transactionKey)
    ALCO_CHRG_APRVL_NO  VARCHAR2(30)  NULL,      -- 제휴사충전승인번호 (나이스 승인번호, 40 행은 나이스 취소 승인번호)
    RESP_CD             VARCHAR2(200) NULL,      -- 응답코드 (성공 0000)
    RESP_MSG            VARCHAR2(510) NULL,      -- 응답메시지
    RGST_ID             VARCHAR2(100) NOT NULL,
    RGST_IP             VARCHAR2(50)  NOT NULL,
    REG_DTM             VARCHAR2(14)  NOT NULL,
    CHGP_ID             VARCHAR2(100) NOT NULL,
    CHGP_IP             VARCHAR2(50)  NOT NULL,
    CHG_DTM             VARCHAR2(14)  NOT NULL,
    CONSTRAINT PK_AP_AUTO_CHRG_REQN_HIS PRIMARY KEY (STLM_KEY, TRAN_TYPE_GBCD)
);
```

시드(로컬): `POSKEY…0001`·`…0002`·`…0003`(TEST0001, 적립, 미처리), `…0004`(거래유형 20 → 조회·갱신 안 됨), `…0005`(`RESP_CD=0000` 처리 완료 → 조회 안 됨).
(이전 캡처에 있던 `REQN_DTM`(요청일시)은 새 캡처에 없어서 로컬에서 제거했다.)

## 처리 흐름

```
C: 난수 행 생성(거래유형 10, RESP_CD 비움) → autoChargePos(V2) 호출(stlmKey, mcustNo 선택)
 ① selectAutoChrgTargetInfo : TRAN_TYPE_GBCD='10' AND RESP_CD IS NULL 인 행만 조회 (이미 결과가 기록된 키는 조회 안 됨 = 이중 결제 방지)
    + CU_CUST_INF 에서 이름/이메일 조회(없는 고객이면 중단)
 ② requestAutoCharge → 토스 승인
 ③ 토스 승인 직후 updateAutoChrgReqnHis : ALCO_TRAN_ID(토스 결제키)만 먼저 저장 (나이스 단계 장애에도 토스 결제 추적)
 ④ 나이스 충전 성공 → updateAutoChrgReqnHis : ALCO_CHRG_APRVL_NO, REAL_CHRG_AMT, RESP_CD=0000, RESP_MSG
 ✕ 어느 단계든 실패 → RESP_CD=던진 예외의 코드(없으면 9999), RESP_MSG 만 기록 (나이스 실패면 토스 결제 자동 취소)
```

- Java 는 새 행을 쌓지 않는다(upsert 없음). 같은 적립(10) 행을 갱신하고, `RESP_CD` 는 최종 결과를 쓸 때만 채워서 ③까지는 조회 가드를 통과한다.
- `updateAutoChrgReqnHis` 는 `WHERE STLM_KEY AND TRAN_TYPE_GBCD AND MCUST_NO AND RESP_CD IS NULL` — 이미 결과가 기록된 키/다른 고객/거래유형 20 행이면 0건(로그만 남기고 결제 결과는 그대로).
- `stlmKey` 가 없는 일반 요청(`/autoCharge`)은 이 테이블을 건드리지 않는다. 직접 취소 API(`/autoChargeCancel`, paymentKey 로 호출)도 이 테이블을 건드리지 않고 `AP_CUST_PNT_AUTO_CHRG_HIS` 이력에만 남긴다.
- 나이스가 실제로는 `APRVL_LEDG_NO` 를 돌려주면 `ALCO_CHRG_APRVL_NO` 는 `selectAlcoChrgAprvlNo`(승인원장번호로 조회)로 찾아서 넣어야 한다. 지금 나이스는 스텁이라 스텁 값을 그대로 저장한다.

## POS 사용취소(40) 흐름 — `/autoChargeCancelPos.nhd`

```
C: 원 충전(10)과 같은 STLM_KEY 로 사용취소(40) 행 생성(RESP_CD 비움) → autoChargeCancelPos 호출(stlmKey, mcustNo·cancelReason 선택)
 ① selectAutoChrgCancelTargetInfo : 40 행(RESP_CD IS NULL) + 같은 키·같은 고객의 원 충전 10 행(RESP_CD='0000') 조인
    → 원 충전의 ALCO_TRAN_ID(토스 paymentKey), ALCO_CHRG_APRVL_NO(나이스 충전 승인번호). 없으면 중단(40 행은 갱신하지 않음)
 ② cancelAutoCharge : 토스 취소 → 이력(AP_CUST_PNT_AUTO_CHRG_HIS, 거래유형 20) 저장
 ③ 토스 취소 직후 40 행 ALCO_TRAN_ID = 취소 건 transactionKey (토스는 취소해도 paymentKey 를 새로 주지 않는다)
 ④ 나이스 충전 취소(requestNiceCancel, 현재 스텁) — 원 나이스 승인번호가 있는 POS 경로에서만
 ⑤ 성공: 40 행 ALCO_CHRG_APRVL_NO(나이스 취소 승인번호), REAL_CHRG_AMT(취소금액), RESP_CD=0000, RESP_MSG
    실패: RESP_CD=던진 예외 코드(토스 code / NICE_CANCEL_FAIL / 없으면 9999), RESP_MSG
```

- 토스가 취소된 뒤 나이스 취소가 실패하면 `NICE_CANCEL_FAIL`(토스는 이미 취소됨 → 수작업/대사 필요)로 기록한다. 같은 키의 40 행은 결과가 기록돼 재처리되지 않는다.
- 직접 취소 API 는 `stlmKey`/나이스 승인번호가 없으므로 이 테이블을 갱신하지 않고 나이스 취소도 호출하지 않는다(보상 처리: 나이스 충전 자체가 실패한 건).
- 취소 금액은 이력(`AP_CUST_PNT_AUTO_CHRG_HIS`)의 원 실충전금액(전액 취소만 지원).

## 사용처

- `PEAAutoChargeDAO.selectAutoChrgTargetInfo` / `updateAutoChrgReqnHis`, `PEAAutoChrgReqnHisVO`
- 서비스 `PEAAutoChargeServiceImpl.selectAutoChrgTargetInfo`(조회) · `requestAutoCharge`(결제 + 결과 갱신) · `requestAutoChargeWithRandomNum`(V2: 둘을 이어서 처리)
- 사용취소: 서비스 `cancelAutoChargeWithRandomNum`(조회 + `cancelAutoCharge`), DAO `selectAutoChrgCancelTargetInfo`, 컨트롤러 `POST /autoChargeCancelPos.nhd`
- 컨트롤러 `POST /autoChargePos.nhd`(컨트롤러가 조회→결제를 이어 붙임), `POST /autoChargePosV2.nhd`(서비스 한 번 호출)
