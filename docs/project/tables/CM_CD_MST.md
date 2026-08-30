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
| 4 | | USE_YN | 사용여부 | VARCHAR2(1) | Y | Y/N |

> 캡처 화면 기준. PK는 `CSF_CD + CD` 조합으로 추정.

## CREATE TABLE (로컬 스켈레톤 DB용)

```sql
CREATE TABLE CM_CD_MST (
    CSF_CD VARCHAR2(30)  NOT NULL,  -- 코드분류코드
    CD     VARCHAR2(10)  NOT NULL,  -- 코드값
    CD_NM  VARCHAR2(100) NULL,      -- 코드명
    USE_YN VARCHAR2(1)   NULL,      -- 사용여부 (Y/N)
    CONSTRAINT PK_CM_CD_MST PRIMARY KEY (CSF_CD, CD)
);

COMMENT ON TABLE  CM_CD_MST        IS '공통코드 상세 마스터';
COMMENT ON COLUMN CM_CD_MST.CSF_CD IS '코드분류코드';
COMMENT ON COLUMN CM_CD_MST.CD     IS '코드값';
COMMENT ON COLUMN CM_CD_MST.CD_NM  IS '코드명';
COMMENT ON COLUMN CM_CD_MST.USE_YN IS '사용여부';
```

## 시드 데이터 (PNT_TYPE_GBCD: 01=일반, 02=충전)

```sql
INSERT INTO CM_CD_MST (CSF_CD, CD, CD_NM, USE_YN) VALUES ('PNT_TYPE_GBCD', '01', '일반', 'Y');
INSERT INTO CM_CD_MST (CSF_CD, CD, CD_NM, USE_YN) VALUES ('PNT_TYPE_GBCD', '02', '충전', 'Y');
```

> 참고: `docs/project/공통코드.md`에는 `02=클럽포인트`로 잘못 정리되어 있었음. SQL Developer 실제 조회 결과(2026-08) 기준 `02=충전`이 맞음 — 문서 수정 필요.
