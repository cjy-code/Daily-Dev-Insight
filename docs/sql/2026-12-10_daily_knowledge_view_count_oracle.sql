-- @date 2026-12-10
-- @desc daily_knowledge.view_count 누락 보정 (Oracle)
--
-- 기존 SQL 어디에도 daily_knowledge.view_count를 만드는 DDL이 없어, 빈 DB에서 README §9.2 순서대로 적용하면
-- 2026-04-15_daily_knowledge_attachment_seed_oracle.sql이 ORA-00904(VIEW_COUNT)로 실패한다.
-- (tech_news.view_count는 2026-04-13_insight_engagement_mvp_oracle.sql이 추가한다.)
-- 기반 테이블(Query.sql 5~46행) 직후, 다른 마이그레이션보다 먼저 실행한다. 이미 컬럼이 있으면 아무것도 하지 않는다.

DECLARE
    v_count NUMBER;
BEGIN
    SELECT COUNT(*)
      INTO v_count
      FROM user_tab_columns
     WHERE table_name = 'DAILY_KNOWLEDGE'
       AND column_name = 'VIEW_COUNT';

    IF v_count = 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE daily_knowledge ADD (view_count NUMBER(19) DEFAULT 0 NOT NULL)';
    END IF;
END;
/
