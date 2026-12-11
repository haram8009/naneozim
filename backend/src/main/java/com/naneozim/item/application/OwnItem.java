package com.naneozim.item.application;

import com.naneozim.item.domain.Item;
import com.naneozim.item.domain.PackingValues;

/** 부른 사람이 보는 짐. 필수 짐이면 values는 부른 사람의 값이다. */
public record OwnItem(Item item, PackingValues values) {}
