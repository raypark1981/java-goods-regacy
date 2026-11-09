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

## 발급(issueOtc) 시 채우는 값 (2026-10-23, 제휴사 요청 반영)

발급 API 는 `mcustNo` 만 받고, 아래 3개 컬럼은 서비스가 채운다(`PEAOtcReq.Issue` 의 `@JsonIgnore` 필드). 검증(`verifyOtc`) 쪽은 기존대로 POS 전달값을 받는다.

| 컬럼 | 값 | 없을 때 |
|---|---|---|
| PTCO_ID | 요청 헤더 `oauserId` 의 앞 4자 (예: `H0000001` → `H000`) | 헤더 없음/4자 미만이면 NULL |
| PTCO_CH_ID | `oauserId` 의 나머지 중 최대 4자 (`0001`) | 4자 이하면 NULL |
| CRD_NO | `PE_CRD_MST.PREP_CRD_NO` (고객번호로 조회) | NOT NULL 컬럼이라 `'-'` 저장. 16 byte 초과면 자르지 않고 `'-'` |

- 확인 필요: `PE_CRD_MST.PREP_CRD_NO` 가 20자인데 `CRD_NO` 는 16 byte 라 같은 번호 체계인지, 카드가 여러 장일 때 기준(현재는 고객번호로 1건 조회).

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

## 활성 OTC 코드 중복 방지 (2026-10-15)

**요청**: 이력 테이블 insert 전에 DB 로 활성 바코드 중 중복 코드가 없는지 검사하는 로직 추가.

**왜 필요한가**: `verifyOtc` 는 `OTC_BCD_CD`(OTC 값)만으로 발급 건을 찾는다(`selectOtcCreHisByCode`, 값이 같으면 최신 `ISSU_DTM` 1건). 활성 코드가 둘 이상 겹치면 엉뚱한 고객의 건이 검증될 수 있다.

**구현**
- `PEAOtcDAO.selectActiveOtcCnt(otcBcdCd, nowDtm)`: `USE_YN='N'` 이고 `VLID_END_DTM >= nowDtm` 인 같은 코드 건수. (활성 = 미사용 + 유효기간 미경과. `verifyOtc` 의 만료 판정 `now > VLID_END_DTM` 과 같은 기준)
- `PEAOtcServiceImpl.issueOtc`: 코드를 만든 뒤 **insert 전에** 위 쿼리로 확인하고, 겹치면 다시 생성(최대 10회). 계속 겹치면 insert 없이 `OTC 발급에 실패했습니다. 다시 시도해주세요.` 로 실패.
- 이미 사용했거나 만료된 코드와 같은 값이 나오는 건 허용 (`verifyOtc` 가 최신 이력을 찾으므로 문제 없음).

**한계 (적용 안 함)**: 확인과 insert 사이에 다른 요청이 같은 코드를 발급하는 동시 경합까지는 못 막는다. 100% 막으려면 DB 유니크 인덱스가 필요하다. 만료 시각은 인덱스에 못 넣어서 "미사용 코드 전체"가 대상이 된다 (만료됐지만 안 쓴 코드와 같은 값이 나오면 insert 가 유니크 위반 → 재시도 처리 필요).

```sql
CREATE UNIQUE INDEX UX_AP_CUST_OTC_CRE_HIS_01
    ON AP_CUST_OTC_CRE_HIS (CASE WHEN USE_YN = 'N' THEN OTC_BCD_CD END);
```
