(ns auto-opti.prng.stateful-wrapper-test
  (:require
   [auto-opti.prng.impl.xoroshiro128 :as opt-prng-xoro]
   [auto-opti.prng.stateful          :as opt-prng-stateful]
   [clojure.test                     :refer [deftest is]]))

(def seed #uuid "9fa7b74d-2414-4815-9cfd-a7b9af715b6a")

(deftest thread-safety-test
  (let [n-threads 8
        n-draws 20000
        draw #(opt-prng-stateful/rnd-int % 0 Integer/MAX_VALUE)
        sequential (let [prng (opt-prng-xoro/make seed)]
                     (doall (repeatedly (* n-threads n-draws) #(draw prng))))
        concurrent (let [prng (opt-prng-xoro/make seed)]
                     (->> (repeatedly n-threads
                                      #(future (doall (repeatedly n-draws (fn [] (draw prng))))))
                          doall
                          (mapcat deref)))]
    (is
     (= (sort sequential) (sort concurrent))
     "Concurrent draws on a shared generator neither lose nor repeat any element of the sequence")))
