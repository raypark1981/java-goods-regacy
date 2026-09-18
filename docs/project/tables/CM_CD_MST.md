# CM_CD_MST (공통코드 상세 마스터)

> **테이블명 해석**: `CM`(공통) + `CD`(코드) + `MST`(마스터)
> **기본 설명**: 공통코드 그룹(`CM_CSF_CD_MST.CSF_CD`)에 속한 개별 코드값 마스터

> **구분**: 기존 테이블 (SQL Developer 캡처로 확인)
> **업무**: CM (공통)
> **용도**: 코드분류별 실제 코드값/코드명 정의

## 컬럼 정의

| 순번 | Key | 컬럼명 | 설명 | Type | Nullable | 비고 |
|------|-----|--------|------|------|----------|------|
| 1 | PK, FK | CSF_CD | 코드분류코드 (`CM_CSF_CD_MST.CSF_CD` 참조) | VARCHAR2(30) | N | |
| 2 | PK | CD | 코드값 | VARCHAR2(10) | N | |
| 3 | | CD_NM | 코드명 | VARCHAR2(100) | Y | |
| 4 | | ADM_SORT_ORDG | 관리자정렬순서 | NUMBER | Y | 2026-09 캡처로 확인 |
| 5 | | USER_SORT_ORDG | 사용자정렬순서 | NUMBER | Y | 2026-09 캡처로 확인 |
| 6 | | USE_YN | 사용여부 | VARCHAR2(1) | Y | Y/N |
| 7 | | CD_MST_I_RMRK | 비고 | VARCHAR2(?) | Y | 2026-09 캡처로 확인, 실제 값은 대부분 NULL |

> 캡처 화면 기준. PK는 `CSF_CD + CD` 조합으로 추정. 캡처에 컬럼 하나 더 있었는데(`CD_M...`으로 잘림) 이름 미확인.

## CREATE TABLE (로컬 스켈레톤 DB용)

```sql
CREATE TABLE CM_CD_MST (
    CSF_CD          VARCHAR2(30)  NOT NULL,  -- 코드분류코드
    CD              VARCHAR2(10)  NOT NULL,  -- 코드값
    CD_NM           VARCHAR2(100) NULL,      -- 코드명
    ADM_SORT_ORDG   NUMBER        NULL,      -- 관리자정렬순서
    USER_SORT_ORDG  NUMBER        NULL,      -- 사용자정렬순서
    USE_YN          VARCHAR2(1)   NULL,      -- 사용여부 (Y/N)
    CD_MST_I_RMRK   VARCHAR2(200) NULL,      -- 비고
    CONSTRAINT PK_CM_CD_MST PRIMARY KEY (CSF_CD, CD)
);

COMMENT ON TABLE  CM_CD_MST               IS '공통코드 상세 마스터';
COMMENT ON COLUMN CM_CD_MST.CSF_CD        IS '코드분류코드';
COMMENT ON COLUMN CM_CD_MST.CD            IS '코드값';
COMMENT ON COLUMN CM_CD_MST.CD_NM         IS '코드명';
COMMENT ON COLUMN CM_CD_MST.ADM_SORT_ORDG IS '관리자정렬순서';
COMMENT ON COLUMN CM_CD_MST.USER_SORT_ORDG IS '사용자정렬순서';
COMMENT ON COLUMN CM_CD_MST.USE_YN        IS '사용여부';
COMMENT ON COLUMN CM_CD_MST.CD_MST_I_RMRK IS '비고';
```

## 시드 데이터

### PNT_TYPE_GBCD (01=일반, 02=충전)

```sql
INSERT INTO CM_CD_MST (CSF_CD, CD, CD_NM, USE_YN) VALUES ('PNT_TYPE_GBCD', '01', '일반', 'Y');
INSERT INTO CM_CD_MST (CSF_CD, CD, CD_NM, USE_YN) VALUES ('PNT_TYPE_GBCD', '02', '충전', 'Y');
```

> 참고: `docs/project/공통코드.md`에는 `02=클럽포인트`로 잘못 정리되어 있었음. SQL Developer 실제 조회 결과(2026-08) 기준 `02=충전`이 맞음 — 문서 수정 필요.

### RSV_CHRG_DLU_GBCD (예약충전일구분코드) - 2026-09 SQL Developer 실제 조회 결과

> **정정**: 처음엔 `01=월`로 시작한다고 잘못 옮겨적었었음. 실제로는 **`01=일`(일요일부터 시작)**. `ADM_SORT_ORDG`도 CD값과 그대로 일치(1~9)함.

| CD | CD_NM | ADM_SORT_ORDG |
|---|---|---|
| 01 | 일 | 1 |
| 02 | 월 | 2 |
| 03 | 화 | 3 |
| 04 | 수 | 4 |
| 05 | 목 | 5 |
| 06 | 금 | 6 |
| 07 | 토 | 7 |
| 08 | 말일 | 8 |
| 09 | 직접입력 | 9 |

> **주의(코드 작성 시 중요)**: 이 순서는 ISO `DayOfWeek`(1=월~7=일)와 시작 요일이 다르다. `PEAAutoChargeServiceImpl.parseWeekdayGbcd()`에서 `cd=1(일)→ISO 7`, `cd=2~7(월~토)→ISO cd-1`로 변환해서 쓴다.

```sql
INSERT INTO CM_CD_MST (CSF_CD, CD, CD_NM, USE_YN) VALUES ('RSV_CHRG_DLU_GBCD', '01', '일', 'Y');
INSERT INTO CM_CD_MST (CSF_CD, CD, CD_NM, USE_YN) VALUES ('RSV_CHRG_DLU_GBCD', '02', '월', 'Y');
INSERT INTO CM_CD_MST (CSF_CD, CD, CD_NM, USE_YN) VALUES ('RSV_CHRG_DLU_GBCD', '03', '화', 'Y');
INSERT INTO CM_CD_MST (CSF_CD, CD, CD_NM, USE_YN) VALUES ('RSV_CHRG_DLU_GBCD', '04', '수', 'Y');
INSERT INTO CM_CD_MST (CSF_CD, CD, CD_NM, USE_YN) VALUES ('RSV_CHRG_DLU_GBCD', '05', '목', 'Y');
INSERT INTO CM_CD_MST (CSF_CD, CD, CD_NM, USE_YN) VALUES ('RSV_CHRG_DLU_GBCD', '06', '금', 'Y');
INSERT INTO CM_CD_MST (CSF_CD, CD, CD_NM, USE_YN) VALUES ('RSV_CHRG_DLU_GBCD', '07', '토', 'Y');
INSERT INTO CM_CD_MST (CSF_CD, CD, CD_NM, USE_YN) VALUES ('RSV_CHRG_DLU_GBCD', '08', '말일', 'Y');
INSERT INTO CM_CD_MST (CSF_CD, CD, CD_NM, USE_YN) VALUES ('RSV_CHRG_DLU_GBCD', '09', '직접입력', 'Y');
```

> **중요 - 의미 재해석**: `01~07`(요일), `08`(말일), `09`(직접입력)이 **하나의 코드그룹**으로 관리됨.
> 즉 `RSV_CHRG_DLU_GBCD`가 "요일 지정이냐 vs 말일이냐 vs 직접입력이냐"를 전부 결정하는 마스터 선택값이고,
> `RSV_CHRG_DLU`(실제 일자 숫자)는 **`RSV_CHRG_DLU_GBCD = '09'`(직접입력)일 때만 의미 있는 보조값**으로 재정리됨.
> (이전엔 "GBCD=요일용, DLU=일자용"으로 주기(매월/매주)에 따라 나뉜다고 추정했었는데, 정정됨.)
