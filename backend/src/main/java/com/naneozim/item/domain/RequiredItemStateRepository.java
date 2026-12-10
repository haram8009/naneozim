package com.naneozim.item.domain;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RequiredItemStateRepository
    extends JpaRepository<RequiredItemState, RequiredItemState.Key> {}
