package com.naneozim.item.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;

/** 필수 짐의 멤버별 값(GLOSSARY RequiredItemState, ADR 0001). 바꿔도 짐의 version은 오르지 않는다(api.md 짐). */
@Entity
@Table(name = "required_item_state")
public class RequiredItemState {

  @EmbeddedId private Key id;

  @Column(name = "trip_id", nullable = false)
  private long tripId;

  @Embedded private PackingValues values;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected RequiredItemState() {}

  public RequiredItemState(long itemId, long memberId, long tripId, PackingValues values) {
    this.id = new Key(itemId, memberId);
    this.tripId = tripId;
    this.values = values;
    this.updatedAt = Instant.now();
  }

  @PreUpdate
  void touch() {
    updatedAt = Instant.now();
  }

  public Key getId() {
    return id;
  }

  public PackingValues getValues() {
    return values;
  }

  @Embeddable
  public record Key(
      @Column(name = "item_id") long itemId, @Column(name = "member_id") long memberId)
      implements Serializable {}
}
