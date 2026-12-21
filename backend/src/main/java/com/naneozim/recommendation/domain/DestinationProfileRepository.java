package com.naneozim.recommendation.domain;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DestinationProfileRepository
    extends JpaRepository<DestinationProfile, DestinationProfile.Key> {}
