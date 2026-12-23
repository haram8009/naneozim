package com.naneozim.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

// 기존 판정·명세 예시를 검증할 때만 검토 완료 상태를 만들고 테스트 뒤 롤백한다.
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Transactional
@Sql(
    statements = {
      "update carriage_rule set scope = 'GENERAL', manual_check_required = false",
      """
  update carriage_review v set reviewed_at = date '2000-01-01', review_due_at = date '2999-12-31',
    evidence = 'test', status = case when exists (
      select 1 from carriage_rule r where r.catalog_item_id = v.catalog_item_id
        and (r.route is null or r.route = v.route)
    ) then 'RULED' else 'EXEMPT' end;
  """
    })
public @interface ReviewedCarriage {}
