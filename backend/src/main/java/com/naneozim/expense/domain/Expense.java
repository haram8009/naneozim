package com.naneozim.expense.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;

/**
 * 지출(GLOSSARY Expense). 행은 멱등키 때문에 SQL(INSERT … ON CONFLICT DO NOTHING)로만 만들고, 읽기와 고치기는 엔티티로 한다.
 * 멤버와 짐은 ID로만 가리킨다(ADR 0007).
 */
@Entity
@Table(name = "expense")
public class Expense {

  @Id private Long id;

  @Column(name = "trip_id", nullable = false)
  private long tripId;

  @Column(nullable = false, length = 20)
  private String title;

  @Column(name = "amount_won", nullable = false)
  private long amountWon;

  @Column(name = "payer_member_id", nullable = false)
  private long payerMemberId;

  @Column(name = "registered_by_member_id", nullable = false)
  private long registeredByMemberId;

  /** 구매 지출이면 공용 짐(S21). */
  @Column(name = "item_id")
  private Long itemId;

  /** 나눌 사람(shareMembers). 행의 trip_id는 FK 검사용이라 SQL로 넣는다. */
  @ElementCollection
  @CollectionTable(name = "expense_share", joinColumns = @JoinColumn(name = "expense_id"))
  @Column(name = "member_id")
  private Set<Long> shareMemberIds = new TreeSet<>();

  @Version private long version;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected Expense() {}

  public Long getId() {
    return id;
  }

  public long getTripId() {
    return tripId;
  }

  public String getTitle() {
    return title;
  }

  public long getAmountWon() {
    return amountWon;
  }

  public long getPayerMemberId() {
    return payerMemberId;
  }

  public long getRegisteredByMemberId() {
    return registeredByMemberId;
  }

  public Long getItemId() {
    return itemId;
  }

  public Set<Long> getShareMemberIds() {
    return new TreeSet<>(shareMemberIds);
  }

  public long getVersion() {
    return version;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
