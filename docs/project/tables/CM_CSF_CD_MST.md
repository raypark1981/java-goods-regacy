# CM_CSF_CD_MST (공통코드 분류 마스터)

> **테이블명 해석**: `CM`(공통) + `CSF`(분류, Classification) + `CD`(코드) + `MST`(마스터)
> **기본 설명**: 공통코드 그룹(대분류) 마스터. `CM_CD_MST`(상세코드)와 짝을 이뤄 전사 공통코드 체계를 구성

> **구분**: 기존 테이블 (SQL Developer 캡처로 확인)
> **업무**: CM (공통)
> **용도**: 공통코드 그룹 정의 및 사용여부 관리

## 컬럼 정의

| 순번 | Key | 컬럼명 | 설명 | Type | Nullable | 비고 |
|------|-----|--------|------|------|----------|------|
| 1 | PK | CSF_CD | 코드분류코드 (그룹 키, 예: `PNT_TYPE_GBCD`) | VARCHAR2(30) | N | |
| 2 | | CSF_CD_DESC | 코드분류설명 | VARCHAR2(200) | Y | |
| 3 | | CSF_CD_NM | 코드분류명 | VARCHAR2(100) | Y | |
| 4 | | TSK_GBCD | 업무구분코드 (예: `AP`) | VARCHAR2(2) | Y | |
| 5 | | USE_YN | 사용여부 | VARCHAR2(1) | Y | Y/N |

> 캡처 화면(SQL Developer "열" 탭) 기준. PK/제약조건은 화면상 명시 안 됨 — `CSF_CD` 단일 PK로 추정.

## CREATE TABLE (로컬 스켈레톤 DB용)

```sql
CREATE TABLE CM_CSF_CD_MST (
    CSF_CD      VARCHAR2(30)  NOT NULL,  -- 코드분류코드
    CSF_CD_DESC VARCHAR2(200) NULL,      -- 코드분류설명
    CSF_CD_NM   VARCHAR2(100) NULL,      -- 코드분류명
    TSK_GBCD    VARCHAR2(2)   NULL,      -- 업무구분코드
    USE_YN      VARCHAR2(1)   NULL,      -- 사용여부 (Y/N)
    CONSTRAINT PK_CM_CSF_CD_MST PRIMARY KEY (CSF_CD)
);

COMMENT ON TABLE  CM_CSF_CD_MST             IS '공통코드 분류 마스터';
COMMENT ON COLUMN CM_CSF_CD_MST.CSF_CD      IS '코드분류코드';
COMMENT ON COLUMN CM_CSF_CD_MST.CSF_CD_DESC IS '코드분류설명';
COMMENT ON COLUMN CM_CSF_CD_MST.CSF_CD_NM   IS '코드분류명';
COMMENT ON COLUMN CM_CSF_CD_MST.TSK_GBCD    IS '업무구분코드';
COMMENT ON COLUMN CM_CSF_CD_MST.USE_YN      IS '사용여부';
```

## 시드 데이터 (PNT_TYPE_GBCD)

```sql
INSERT INTO CM_CSF_CD_MST (CSF_CD, CSF_CD_DESC, CSF_CD_NM, TSK_GBCD, USE_YN)
VALUES ('PNT_TYPE_GBCD', '포인트유형구분코드', '포인트유형구분코드', 'AP', 'Y');
```
