package hmmbl.openapi.ordersheet.service.dao;

import hmmbl.openapi.ordersheet.vo.OrderSheetAutoChrgVO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 참여사 주문서 Open API가 DB를 직접 조회할 때 쓰는 DAO (openapi.ordersheet.source=db 일 때만 사용).
 * Open API 프로젝트가 DB에 직접 붙을 수 없으면 이 DAO와 매퍼 XML은 쓰지 않는다.
 */
@Mapper
public interface OrderSheetOpenApiDAO {

    /** CU_CUST_INF에 고객이 존재하는지 조회. 존재하면 1, 없으면 null. */
    Integer selectCustExists(String mcustNo);

    /** 고객의 가용포인트(AP_CUST_PNT_INF.AVLB_PNT) 조회. 고객 행이 없으면 null. */
    Integer selectAvlbPnt(String mcustNo);

    /** 자동충전 설정과 1순위 계좌 조회. 자동충전 신청 이력이 없으면 null. */
    OrderSheetAutoChrgVO selectAutoChrg(String mcustNo);
}
