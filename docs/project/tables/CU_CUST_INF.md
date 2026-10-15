# CU_CUST_INF (고객정보)

> **테이블명 해석**: `CU`(화면/고객) + `CUST`(고객) + `INF`(정보)
> **기본 설명**: 고객 마스터 정보를 관리하는 테이블. 회사 소스 캡처(`SELECT A.MOPH_NO FROM CU_CUST_INF A WHERE A.MCUST_NO = ...`)에서 확인된 실제 테이블

> **구분**: 로컬 스켈레톤 DB용 최소 버전 (전체 컬럼 구조는 미확인, `MCUST_NO` 존재 여부 검증 목적으로만 최소 컬럼 구성)
> **업무**: CU (화면/고객)
> **용도**: OTC 발급/검증 시 "존재하는 고객인지" 확인용

## 컬럼 정의 (로컬 최소 버전 — 실제 회사 테이블은 훨씬 많은 컬럼을 가질 것으로 추정)

| 순번 | Key | 컬럼명 | 설명 | Type | Nullable | 비고 |
|------|-----|--------|------|------|----------|------|
| 1 | PK | MCUST_NO | 통합고객번호 | VARCHAR2(10) | N | |
| 2 | | MOPH_NO | 휴대전화번호 | VARCHAR2(20) | Y | 회사 소스 캡처에서 확인된 컬럼 |
| 3 | | RGST_ID | 등록자ID | VARCHAR2(100) | N | |
| 4 | | RGST_IP | 등록자IP | VARCHAR2(50) | N | |
| 5 | | REG_DTM | 등록일시 | VARCHAR2(14) | N | yyyyMMddHHmmss |
| 6 | | CHGP_ID | 변경자ID | VARCHAR2(100) | N | |
| 7 | | CHGP_IP | 변경자IP | VARCHAR2(50) | N | |
| 8 | | CHG_DTM | 변경일시 | VARCHAR2(14) | N | yyyyMMddHHmmss |
| 9 | | CUST_NM | 고객명 | VARCHAR2(100) | Y | 2026-09-30 추가 |
| 10 | | EMAIL_ADR | 이메일주소 | VARCHAR2(100) | Y | 2026-09-30 추가 |

> **주의**: 실제 회사 `CU_CUST_INF`는 이름/생년월일/CI연계정보 등 훨씬 많은 고객 속성을 가진 핵심 마스터일 가능성이 높다. 여기선 "고객 존재 여부 확인"이라는 좁은 목적으로만 최소 컬럼을 만들었다.
>
> **2026-10-12 정정**: 이메일 컬럼 실제 이름은 `EMAIL_ADR`(회사 소스 캡처 `B.EMAIL_ADR AS CUSTOMER_EMAIL` 확인). 처음에 `EMAIL_ADDR`로 추정해 만들었던 걸 로컬 DB/쿼리/문서 모두 정정.
>
> **2026-09-30 갱신**: `CUST_NM`(고객명), `EMAIL_ADR`(이메일주소) 컬럼 추가. sbatch-api의 예약충전 배치가
> 토스 빌링 결제 요청(`customerName`/`customerEmail`) 시 이 테이블에서 직접 조회해서 채우기 위함 —
> 자동충전(`PEAAutoChargeReq.Charge`)처럼 요청 파라미터로 받는 게 아니라 배치라 요청자가 없어서 조회 방식을 씀.

## CREATE TABLE (로컬 스켈레톤 DB용)

```sql
CREATE TABLE CU_CUST_INF (
    MCUST_NO  VARCHAR2(10)  NOT NULL,
    MOPH_NO   VARCHAR2(20)  NULL,
    RGST_ID   VARCHAR2(100) NOT NULL,
    RGST_IP   VARCHAR2(50)  NOT NULL,
    REG_DTM   VARCHAR2(14)  NOT NULL,
    CHGP_ID   VARCHAR2(100) NOT NULL,
    CHGP_IP   VARCHAR2(50)  NOT NULL,
    CHG_DTM   VARCHAR2(14)  NOT NULL,
    CUST_NM   VARCHAR2(100) NULL,
    EMAIL_ADR VARCHAR2(100) NULL,
    CONSTRAINT PK_CU_CUST_INF PRIMARY KEY (MCUST_NO)
);
```

## 시드 데이터

```sql
INSERT INTO CU_CUST_INF (MCUST_NO, MOPH_NO, RGST_ID, RGST_IP, REG_DTM, CHGP_ID, CHGP_IP, CHG_DTM, CUST_NM, EMAIL_ADR)
VALUES ('TEST0001', '01000000001', 'SYSTEM', '127.0.0.1', TO_CHAR(SYSDATE,'YYYYMMDDHH24MISS'), 'SYSTEM', '127.0.0.1', TO_CHAR(SYSDATE,'YYYYMMDDHH24MISS'), '테스트일', 'test0001@example.com');

INSERT INTO CU_CUST_INF (MCUST_NO, MOPH_NO, RGST_ID, RGST_IP, REG_DTM, CHGP_ID, CHGP_IP, CHG_DTM, CUST_NM, EMAIL_ADR)
VALUES ('TEST0002', '01000000002', 'SYSTEM', '127.0.0.1', TO_CHAR(SYSDATE,'YYYYMMDDHH24MISS'), 'SYSTEM', '127.0.0.1', TO_CHAR(SYSDATE,'YYYYMMDDHH24MISS'), '테스트이', 'test0002@example.com');
```

기존 테스트에서 쓰던 `TEST0001`, `TEST0002`를 그대로 시드해서, 고객 존재 검증이 추가돼도 기존 테스트 흐름이 깨지지 않도록 했다.

## 사용처

- `PEAOtcServiceImpl.validateCustExists()` — `issueOtc`(요청의 mcustNo), `verifyOtc`(OTC 소유자 mcustNo) 양쪽에서 호출. 존재하지 않으면 `IllegalStateException("존재하지 않는 고객입니다.")`
