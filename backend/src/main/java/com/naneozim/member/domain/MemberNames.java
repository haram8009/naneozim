package com.naneozim.member.domain;

/** 화면에 보일 멤버 이름의 SQL 식. 나간 멤버도 읽는 쿼리는 {@code m.name} 대신 이것을 쓴다. */
public final class MemberNames {

  /**
   * {@code member m}의 이름. 탈퇴한 멤버는 한 방에 한 명이면 '탈퇴한 멤버', 둘부터 탈퇴한 순서로 번호가 붙는다(GLOSSARY). 지출이 없는 사람도
   * 세므로 지출을 지워도 번호가 바뀌지 않는다.
   */
  public static final String DISPLAY_NAME =
      """
      case
        when m.withdrawn_at is null then m.name
        when (select count(*) from member w
              where w.trip_id = m.trip_id and w.withdrawn_at is not null) = 1 then '탈퇴한 멤버'
        else '탈퇴한 멤버 ' || (select count(*) from member w
              where w.trip_id = m.trip_id
                and (w.withdrawn_at, w.id) <= (m.withdrawn_at, m.id))
      end
      """;

  private MemberNames() {}
}
