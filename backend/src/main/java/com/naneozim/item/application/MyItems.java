package com.naneozim.item.application;

import com.naneozim.item.domain.Item;
import com.naneozim.item.domain.PersonalItem;
import com.naneozim.item.domain.RequiredItemState;
import com.naneozim.item.domain.SharedItem;
import com.naneozim.member.application.Membership;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 짐(api.md 짐 GET /me/items, S8, NT34): 내가 가져가는 공용 짐, 필수 짐의 내 값, 내 개인 짐. 남의 짐은 읽지 않는다. */
@Service
public class MyItems {

  private final Membership membership;
  private final EntityManager em;
  private final PurchaseExpenses purchases;

  MyItems(Membership membership, EntityManager em, PurchaseExpenses purchases) {
    this.membership = membership;
    this.em = em;
    this.purchases = purchases;
  }

  /** 공용 → 필수 → 개인, 그 안에서는 만든 차례. 멤버가 아니면 404 TRIP_NOT_FOUND. */
  @Transactional(readOnly = true)
  public List<OwnItem> list(long tripId, long userId) {
    long me = membership.requireMemberId(tripId, userId);
    List<OwnItem> result = new ArrayList<>();
    var bought = purchases.inTrip(tripId, me);
    em.createQuery(
            "select s from SharedItem s where s.tripId = :tripId and s.assigneeMemberId = :me"
                + " order by s.id",
            SharedItem.class)
        .setParameter("tripId", tripId)
        .setParameter("me", me)
        .getResultList()
        .forEach(s -> result.add(new OwnItem(s, s.getValues()).withPurchase(bought)));
    Map<Long, RequiredItemState> mine =
        em
            .createQuery(
                "select r from RequiredItemState r where r.tripId = :tripId and r.id.memberId = :me",
                RequiredItemState.class)
            .setParameter("tripId", tripId)
            .setParameter("me", me)
            .getResultList()
            .stream()
            .collect(Collectors.toMap(r -> r.getId().itemId(), r -> r));
    if (!mine.isEmpty()) {
      em.createQuery("select i from Item i where i.id in :ids order by i.id", Item.class)
          .setParameter("ids", mine.keySet())
          .getResultList()
          .forEach(i -> result.add(new OwnItem(i, mine.get(i.getId()).getValues())));
    }
    em.createQuery(
            "select p from PersonalItem p where p.tripId = :tripId and p.ownerMemberId = :me"
                + " order by p.id",
            PersonalItem.class)
        .setParameter("tripId", tripId)
        .setParameter("me", me)
        .getResultList()
        .forEach(p -> result.add(new OwnItem(p, p.getValues())));
    return result;
  }
}
