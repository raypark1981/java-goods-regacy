# AP_AUTO_CHRG_REQN_HIS (자동충전요청이력)

> **테이블명 해석**: `AP`(승인) + `AUTO`(자동) + `CHRG`(충전) + `REQN`(요청) + `HIS`(이력)
> **출처**: 사용자가 **초안 예제**로 보여준 DB 클라이언트 캡처(2026-10-12) 기준. 회사에서 확정된 구조가 아님 - 컬럼/PK 는 바뀔 수 있다. PK는 캡처에 안 보여 **`STLM_KEY` 단독으로 가정**(추정). 계좌순번(`ACNT_SEQ`) 컬럼은 없음 - 계좌는 고객의 자동충전 1순위를 쓴다.
> **업무**: AP (승인) / PE (선불충전)
> **용도**: POS 결제 중 포인트가 부족할 때 **C 승인 서버(Tmax)가 난수 결제KEY와 충전금액을 저장**해 두고 `autoChargePos.nhd` API 를 호출하면, Java 가 이 키로 충전금액/계좌를 조회해서 기존 자동충전(`requestAutoCharge`)을 호출한다. 호출자가 금액을 임의로 못 넘기게(DB 값만 신뢰) 하는 용도.

## 컬럼 정의

| 순번 | Key | 컬럼명 | 설명 | Type | Nullable | 비고 |
|------|-----|--------|------|------|----------|------|
| 1 | PK(추정) | STLM_KEY | 결제KEY | VARCHAR2(20) | N | C 가 만든 난수. 토스 orderId(`POS_` + 결제KEY)로도 쓰여 재호출 이중결제 방지 |
| 2 | | REQN_DTM | 요청일시 | VARCHAR2(14) | N | yyyyMMddHHmmss |
| 3 | | MCUST_NO | 통합고객번호 | VARCHAR2(10) | N | |
| 4 | | REAL_CHRG_AMT | 실충전금액 | NUMBER | N | 충전 요청 금액(`requestAutoCharge` 의 부족금액으로 쓰이고 1만원 단위 올림됨) |
| 5 | | RGST_ID | 등록자ID | VARCHAR2(100) | N | |
| 6 | | RGST_IP | 등록자IP | VARCHAR2(50) | N | |
| 7 | | REG_DTM | 등록일시 | VARCHAR2(14) | N | |
| 8 | | CHGP_ID | 변경자ID | VARCHAR2(100) | N | |
| 9 | | CHGP_IP | 변경자IP | VARCHAR2(50) | N | |
| 10 | | CHG_DTM | 변경일시 | VARCHAR2(14) | N | |

## CREATE TABLE (로컬 스켈레톤 DB용)

```sql
CREATE TABLE AP_AUTO_CHRG_REQN_HIS (
    STLM_KEY       VARCHAR2(20)  NOT NULL,  -- 결제KEY (난수)
    REQN_DTM       VARCHAR2(14)  NOT NULL,  -- 요청일시
    MCUST_NO       VARCHAR2(10)  NOT NULL,  -- 통합고객번호
    REAL_CHRG_AMT  NUMBER        NOT NULL,  -- 실충전금액
    RGST_ID        VARCHAR2(100) NOT NULL,
    RGST_IP        VARCHAR2(50)  NOT NULL,
    REG_DTM        VARCHAR2(14)  NOT NULL,
    CHGP_ID        VARCHAR2(100) NOT NULL,
    CHGP_IP        VARCHAR2(50)  NOT NULL,
    CHG_DTM        VARCHAR2(14)  NOT NULL,
    CONSTRAINT PK_AP_AUTO_CHRG_REQN_HIS PRIMARY KEY (STLM_KEY)
);
```

시드: `POSKEY00000000000001`(TEST0001, 2,000원), `POSKEY00000000000002`(TEST0001, 10,000원), `POSKEY00000000000003`(TEST0001, 10,000원).

## 사용처

- `PEAAutoChargeDAO.selectAutoChrgTargetInfo` — 난수 결제KEY(`stlmKey`, `PEAAutoChargeReq.ChargeRanNum`) 로 조회해 `PEAAutoChargeReq.Charge`(고객번호 + 충전금액)를 채움. 요청의 `mcustNo` 는 선택 - 있으면 그 고객의 키인지도 확인. 서비스 `selectAutoChrgTargetInfo` 가 이어서 `CU_CUST_INF` 에서 고객명/이메일을 조회해 `Charge.customerName/customerEmail`(`@JsonIgnore`, 요청 JSON 으로는 안 받음)에 채우고, 없는 고객이면 중단. 계좌는 비워 두고 `requestAutoCharge` 가 고객의 자동충전 1순위(`PTY1_ACNT_SEQ`) 계좌를 사용
- 컨트롤러 `POST /autoChargePos.nhd`(`requestAutoChargeWithRandomNum`) → 서비스 `selectAutoChrgTargetInfo` 로 `Charge` 를 채운 뒤 → 기존 `requestAutoCharge` 호출 (회사 소스의 `requestAutoChargeWithFullInfo` 와 같은 역할)
- 컨트롤러 `POST /autoChargePosV2.nhd`(`requestAutoChargePosV2`) → 서비스 `requestAutoChargeWithRandomNum` 한 번 호출. 조회 → `Charge` 채우기 → `requestAutoCharge` 순서를 서비스가 쥔다 (`/autoChargePos` 는 컨트롤러가 두 서비스 메서드를 이어 붙이는 방식으로 그대로 유지)
