# AP_CUST_OTC_CRE_HIS (고객 OTC 생성 이력)

> **테이블명 해석**: `AP`(승인) + `CUST`(고객) + `OTC`(One-Time Code) + `CRE`(생성) + `HIS`(이력)
> **기본 설명**: 고객에게 발급된 OTC(바코드용 일회성 코드)의 생성/사용 이력을 관리하는 테이블

> **구분**: 기존 테이블 (SQL Developer 캡처로 확인)
> **업무**: AP (승인)
> **용도**: OTC 바코드 발급 이력 저장 및 사용(승인) 처리 시 상태 갱신

## 컬럼 정의

| 순번 | Key | 컬럼명 | 설명 | Type | Nullable | 비고 |
|------|-----|--------|------|------|----------|------|
| 1 | PK | MCUST_NO | 통합고객번호 | VARCHAR2(10 BYTE) | N | |
| 2 | PK | OTC_CRE_SEQ | OTC생성순번 | NUMBER | N | |
| 3 | | OTC_BCD_CD | OTC번호 | VARCHAR2(20 BYTE) | N | 바코드에 실제로 인코딩되는 값 |
| 4 | | ISSU_DTM | 발급일시 | VARCHAR2(14 BYTE) | N | yyyyMMddHHmmss |
| 5 | | VLID_END_DTM | 유효종료일시 | VARCHAR2(14 BYTE) | N | yyyyMMddHHmmss, OTC 만료시각 |
| 6 | | USE_YN | 사용여부 | VARCHAR2(1 BYTE) | Y | Y/N |
| 7 | | USE_DTM | 사용일시 | VARCHAR2(14 BYTE) | Y | 검증(사용) 처리된 시각 |
| 8 | | APRVL_LEDG_NO | 승인원장번호 | VARCHAR2(18 BYTE) | Y | POS 호출 시 전달받아 그대로 저장 |
| 9 | | APLEDG_PTCNO | 승인원장상세번호 | VARCHAR2(19 BYTE) | Y | POS 호출 시 전달받아 그대로 저장 |
| 10 | | PTCO_ID | 참여사ID | VARCHAR2(4 BYTE) | Y | POS 호출 시 전달받아 그대로 저장 |
| 11 | | PTCO_CH_ID | 참여사채널ID | VARCHAR2(4 BYTE) | Y | POS 호출 시 전달받아 그대로 저장 |
| 12 | | CRD_NO | 카드번호 | VARCHAR2(16 BYTE) | N | POS 호출 시 전달받아 저장. 마스킹은 필요 시점에 별도 구현 |
| 13 | | RGST_ID | 등록자ID | VARCHAR2(100 BYTE) | N | |
| 14 | | RGST_IP | 등록자IP | VARCHAR2(50 BYTE) | N | |
| 15 | | REG_DTM | 등록일시| VARCHAR2(14 BYTE) | N | |
| 16 | | CHGP_ID | 변경자ID | VARCHAR2(100 BYTE) | N | |
| 17 | | CHGP_IP | 변경자IP | VARCHAR2(50 BYTE) | N | |
| 18 | | CHG_DTM | 변경일시 | VARCHAR2(14 BYTE) | N | |

> PK: `MCUST_NO + OTC_CRE_SEQ` (확인 완료)

## OTC 개념 문서와의 매핑

[OTC바코드_API_구성정리.md](../../todo/OTC바코드_API_구성정리.md)에서 정리한 개념 대비 실제 컬럼 매핑 추정:

| 개념 문서 | 실제 컬럼 |
|---|---|
| OTC 값 (예: `A83K91XZ`) | `OTC_BCD_CD` |
| 발급 시각 | `ISSU_DTM` |
| 만료시간(`expiresAt`) | `VLID_END_DTM` |
| 사용여부(`USED`) | `USE_YN` |
| 사용 처리 시각 | `USE_DTM` |

개념 문서에서는 "회원번호 등 실제 정보를 바코드에 노출하지 않는다"고 정리했었는데, 실제 테이블에는 `CRD_NO`(카드번호)가 별도 컬럼으로 같이 저장된다. 이건 OTC 발급 자체가 카드번호 기준이라서가 아니라, **POS 호출 시 전달받는 값을 그대로 저장하는 컬럼**이라서다 (아래 확인 완료 참고).

## 확인 완료

- **PK**: `MCUST_NO + OTC_CRE_SEQ`
- **USE_YN**: 단순 Y/N 플래그 (별도 공통코드 아님)
- **APRVL_LEDG_NO / APLEDG_PTCNO / PTCO_ID / PTCO_CH_ID**: POS 호출 시 전달받아 그대로 저장하는 값 (자체 채번/생성 아님)
- **CRD_NO**: POS 호출 시 전달받아 저장. 마스킹은 필요 시점에 별도 구현
- **날짜 컬럼 포맷(VARCHAR2(14))**: 다른 테이블과 동일하게 `yyyyMMddHHmmss` 문자열 포맷

---

## CREATE TABLE (로컬 스켈레톤 DB용)

`OTC_CRE_SEQ`는 DB 시퀀스가 아니라 **고객별(MCUST_NO) +1 채번** 방식이다 (`ACNT_SEQ`, `REQ_SEQ`와 동일 패턴 — `selectMaxOtcCreSeq`로 현재 최대값 조회 후 Java에서 +1).

```sql
CREATE TABLE AP_CUST_OTC_CRE_HIS (
    MCUST_NO      VARCHAR2(10)  NOT NULL,  -- 통합고객번호
    OTC_CRE_SEQ   NUMBER        NOT NULL,  -- OTC생성순번
    OTC_BCD_CD    VARCHAR2(20)  NOT NULL,  -- OTC번호 (바코드 인코딩값)
    ISSU_DTM      VARCHAR2(14)  NOT NULL,  -- 발급일시 (yyyyMMddHHmmss)
    VLID_END_DTM  VARCHAR2(14)  NOT NULL,  -- 유효종료일시 (yyyyMMddHHmmss)
    USE_YN        VARCHAR2(1)   NULL,      -- 사용여부 (Y/N)
    USE_DTM       VARCHAR2(14)  NULL,      -- 사용일시
    APRVL_LEDG_NO VARCHAR2(18)  NULL,      -- 승인원장번호 (POS 전달값)
    APLEDG_PTCNO  VARCHAR2(19)  NULL,      -- 승인원장상세번호 (POS 전달값)
    PTCO_ID       VARCHAR2(4)   NULL,      -- 참여사ID (POS 전달값)
    PTCO_CH_ID    VARCHAR2(4)   NULL,      -- 참여사채널ID (POS 전달값)
    CRD_NO        VARCHAR2(16)  NOT NULL,  -- 카드번호 (POS 전달값, 발급 시점엔 '-' 플레이스홀더)
    RGST_ID       VARCHAR2(100) NOT NULL,  -- 등록자ID
    RGST_IP       VARCHAR2(50)  NOT NULL,  -- 등록자IP
    REG_DTM       VARCHAR2(14)  NOT NULL,  -- 등록일시
    CHGP_ID       VARCHAR2(100) NOT NULL,  -- 변경자ID
    CHGP_IP       VARCHAR2(50)  NOT NULL,  -- 변경자IP
    CHG_DTM       VARCHAR2(14)  NOT NULL,  -- 변경일시
    CONSTRAINT PK_AP_CUST_OTC_CRE_HIS PRIMARY KEY (MCUST_NO, OTC_CRE_SEQ)
);
```

## 서비스 로직 요약

- **발급(`PEAOtcServiceImpl.issueOtc`)**: `OTC_CRE_SEQ`는 `selectMaxOtcCreSeq(mcustNo)`로 해당 고객의 최댓값을 조회한 뒤 +1(없으면 1). `OTC_BCD_CD`는 `"750003"`으로 시작하는 20자리 숫자(뒤 14자리는 `SecureRandom`으로 채움), 유효시간은 임시로 발급시점 +5분(`OTC_VALID_MINUTES`, 확정 아님)
- **검증(`PEAOtcServiceImpl.verifyOtc`)**: `OTC_BCD_CD`로 조회 → 존재/만료/사용여부 순으로 확인 → 정상이면 `USE_YN='Y'` + POS 전달값(`APRVL_LEDG_NO` 등) 저장. `updateOtcUsed` 쿼리에 `AND USE_YN='N'` 조건을 걸어, 동시에 같은 OTC로 두 번 검증 요청이 들어와도 하나만 성공하도록 방어했다.
