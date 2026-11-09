package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.vo.PEAAutoChargeVO;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** DB 없이 MyBatis 가 만들어 주는 SQL(동적 SQL 분기)만 확인한다. 실제 실행 결과는 Oracle 에서 확인해야 한다. */
public class PEAChrgAcntListSqlTest {

    private String listSql(String rsvChrgYn) throws Exception {
        Configuration configuration = new Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        String resource = "mapper/pe/pea/PEAAutoChargeMapper.xml";

        try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
            new XMLMapperBuilder(in, configuration, resource, configuration.getSqlFragments()).parse();
        }

        PEAAutoChargeVO filter = new PEAAutoChargeVO();
        filter.setMcustNo("TEST0001");
        filter.setRsvChrgYn(rsvChrgYn);

        return configuration.getMappedStatement("hmmbl.pe.pea.service.dao.PEAAutoChargeDAO.selectChrgAcntList")
                .getBoundSql(filter).getSql().replaceAll("\\s+", " ");
    }

    @Test
    void 예약충전_목록은_자동충전_순위_없이_등록순으로_정렬한다() throws Exception {
        String sql = listSql("Y");

        assertTrue(sql.contains("ORDER BY m.REG_DTM ASC , m.ACNT_SEQ ASC"), sql);
        assertFalse(sql.contains("d.PTY1_ACNT_SEQ THEN 0"), sql);
    }

    @Test
    void 자동충전_목록은_1순위_2순위_먼저_나머지는_등록순이다() throws Exception {
        for (String flag : new String[]{null, "N", ""}) {
            String sql = listSql(flag);

            assertTrue(sql.contains("WHEN m.ACNT_SEQ = d.PTY1_ACNT_SEQ THEN 0 WHEN m.ACNT_SEQ = d.PTY2_ACNT_SEQ THEN 1 ELSE 2 END ASC , m.LVL_PRTY ASC , m.ACNT_SEQ ASC"), "flag=" + flag + " " + sql);
            assertFalse(sql.contains("m.REG_DTM ASC"), "flag=" + flag + " " + sql);
        }
    }

    @Test
    void 계좌_삭제는_DEL_YN과_BILL_KEY_NULL을_한번에_UPDATE한다() throws Exception {
        Configuration configuration = new Configuration();
        String resource = "mapper/pe/pea/PEAAutoChargeMapper.xml";
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
            new XMLMapperBuilder(in, configuration, resource, configuration.getSqlFragments()).parse();
        }

        PEAAutoChargeVO filter = new PEAAutoChargeVO();
        filter.setMcustNo("TEST0001");
        filter.setAcntSeq(1);
        String sql = configuration.getMappedStatement("hmmbl.pe.pea.service.dao.PEAAutoChargeDAO.deleteChrgAcnt")
                .getBoundSql(filter).getSql().replaceAll("\\s+", " ");

        assertTrue(sql.startsWith("/* PEAAutoChargeDAO.deleteChrgAcnt */ UPDATE AP_CUST_CHRG_ACNT_MNG SET DEL_YN = 'Y'"), sql);
        assertTrue(sql.contains("BILL_KEY = NULL"), sql);
        assertFalse(sql.contains("DELETE FROM"), sql);
    }
}
