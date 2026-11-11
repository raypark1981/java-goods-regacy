-- 로컬(docker mmall-oracle)용 충전 원장 테이블 (회사 DB 의 AP_TRAN_LEDG_DTL / AP_TRAN_LEDG_PTC_DTL 에서
-- 충전 완료 화면이 쓰는 컬럼만 뽑은 축소판). 회사 DB 에는 이미 있으니 회사에서는 실행하지 않는다.
-- 실행: docker exec -i mmall-oracle sqlplus -s mmall/mmall123@//localhost:1521/XEPDB1 < docs/sql/local-charge-ledger-tables.sql

-- 거래원장상세: 승인원장번호(APRVL_LEDG_NO)별 충전 직전 잔액(BEF_RMND_PNT). TRAN_TYPE_GBCD '10' = 충전
CREATE TABLE AP_TRAN_LEDG_DTL (
    APRVL_LEDG_NO   VARCHAR2(20)  NOT NULL,
    MCUST_NO        VARCHAR2(20)  NOT NULL,
    TRAN_TYPE_GBCD  VARCHAR2(2)   NOT NULL,
    BEF_RMND_PNT    NUMBER(15)    NOT NULL,
    REG_DTM         VARCHAR2(14)  NOT NULL,
    CONSTRAINT PK_AP_TRAN_LEDG_DTL PRIMARY KEY (APRVL_LEDG_NO)
);

-- 거래원장참여사상세: 그 거래로 발생한 포인트(OCRN_PNT). 유니크키는 APLEDG_PTCNO(승인원장상세번호)
CREATE TABLE AP_TRAN_LEDG_PTC_DTL (
    APLEDG_PTCNO    VARCHAR2(30)  NOT NULL,
    APRVL_LEDG_NO   VARCHAR2(20)  NOT NULL,
    OCRN_PNT        NUMBER(15)    NOT NULL,
    REG_DTM         VARCHAR2(14)  NOT NULL,
    CONSTRAINT PK_AP_TRAN_LEDG_PTC_DTL PRIMARY KEY (APLEDG_PTCNO)
);

CREATE INDEX IX_AP_TRAN_LEDG_PTC_DTL_01 ON AP_TRAN_LEDG_PTC_DTL (APRVL_LEDG_NO);
EXIT
