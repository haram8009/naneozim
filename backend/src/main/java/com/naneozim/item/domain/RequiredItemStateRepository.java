package com.naneozim.item.domain;

import java.util.Optional;
import org.springframework.data.repository.Repository;

/**
 * 읽기만 한다. 값 행은 이미 있는 값과 체크를 덮어쓰지 않도록 INSERT … ON CONFLICT DO NOTHING으로만 만든다({@code
 * DefaultItemList}, data-model required_item_state).
 */
public interface RequiredItemStateRepository
    extends Repository<RequiredItemState, RequiredItemState.Key> {

  Optional<RequiredItemState> findById(RequiredItemState.Key id);
}
