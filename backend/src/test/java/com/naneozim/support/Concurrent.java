package com.naneozim.support;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** 동시 요청 테스트에서 요청들을 실제로 겹쳐 보낸다. */
public final class Concurrent {

  private Concurrent() {}

  /** 요청마다 스레드를 하나씩 두고 시작 신호에 맞춰 한꺼번에 보낸다. 결과는 넘긴 순서대로. */
  public static <T> List<T> atOnce(List<? extends Callable<T>> requests) throws Exception {
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(requests.size());
    try {
      List<Future<T>> results = new ArrayList<>();
      for (Callable<T> request : requests) {
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  return request.call();
                }));
      }
      start.countDown();
      List<T> values = new ArrayList<>();
      for (Future<T> result : results) {
        values.add(result.get(20, TimeUnit.SECONDS));
      }
      return values;
    } finally {
      pool.shutdownNow();
    }
  }
}
