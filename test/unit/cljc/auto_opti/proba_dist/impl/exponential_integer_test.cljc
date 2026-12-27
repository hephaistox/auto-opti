(ns auto-opti.proba-dist.impl.exponential-integer-test
  (:require
   #?@(:clj [[clojure.test :refer [deftest is]]]
       :cljs [[cljs.test :refer [deftest is] :include-macros true]])
   [auto-opti.maths                               :as opt-maths]
   [auto-opti.prng.impl.xoroshiro128              :as opt-prng-xoro]
   [auto-opti.prng.stateful                       :as opt-prng-stateful]
   [auto-opti.proba-dist                          :as opt-distribution-prot]
   [auto-opti.proba-dist.impl.exponential-integer :as sut]))

(def uuid-stub #uuid "760c96be-38e4-451f-92ad-674b27121298")

(deftest draw-test
  (is (= (-> (opt-prng-xoro/make uuid-stub)
             (sut/make 2.0)
             opt-distribution-prot/draw)
         1)
      "Draw returns an integer"))

(deftest rate-test
  (is (nil? (sut/make (opt-prng-xoro/make uuid-stub) 0)) "A zero rate builds nothing")
  (is (nil? (sut/make (opt-prng-xoro/make uuid-stub) -2.0)) "A negative rate builds nothing")
  (is (nil? (sut/make (opt-prng-xoro/make uuid-stub) nil)) "A missing rate builds nothing"))

(deftest draw-zero-test
  (is (zero? (-> #_{:clj-kondo/ignore [:missing-protocol-method]}
                 (reify
                  opt-prng-stateful/PRNG
                    (rnd-double [_ _ _] 0.0))
                 (sut/make 2.0)
                 opt-distribution-prot/draw))
      "A uniform draw of 0.0 gives 0, not infinity"))

(deftest median-test
  (is (= (-> (opt-prng-xoro/make uuid-stub)
             (sut/make 2.0)
             opt-distribution-prot/median)
         0)
      "Is the median of exponential 2 is 0"))

(deftest cumulative-test
  (let [d (sut/make (opt-prng-xoro/make uuid-stub) 2.0)]
    (is (opt-maths/approx= 1e-9 0.8646647168 (opt-distribution-prot/cumulative d 0))
        "0 is drawn for the real numbers up to 1")
    (is (= (opt-distribution-prot/cumulative d 0) (opt-distribution-prot/cumulative d 0.4))
        "Nothing is drawn between two integers")
    (is (zero? (opt-distribution-prot/cumulative d -1)) "Nothing is drawn below 0")))

(deftest minimun-test
  (is (-> (sut/make (opt-prng-xoro/make uuid-stub) 2.0)
          opt-distribution-prot/minimum
          zero?)
      "Minimum"))

(deftest maximun-test
  (is (-> (opt-prng-xoro/make uuid-stub)
          (sut/make 2.0)
          opt-distribution-prot/maximum
          opt-maths/infinite?)
      "Maximum"))

(deftest quantile-test
  (let [d (sut/make (opt-prng-xoro/make uuid-stub) 0.3)]
    (is (= [0 0 2 opt-maths/infinity] (map #(opt-distribution-prot/quantile d %) [0 0.1 0.5 1]))
        "Quantiles are integers")))

(def assembly-test-res
  {0 36185
   7 8982
   59 1
   20 672
   58 1
   27 144
   1 29708
   24 304
   39 23
   46 5
   4 16235
   15 1774
   48 2
   50 1
   21 579
   31 63
   32 58
   40 13
   33 59
   13 2743
   22 433
   36 35
   41 4
   43 12
   61 1
   29 104
   44 4
   6 10853
   28 124
   25 231
   34 40
   17 1270
   3 19621
   12 3214
   2 24414
   23 359
   47 2
   35 37
   19 873
   11 4040
   9 5986
   5 13543
   14 2139
   45 3
   26 204
   16 1490
   38 10
   30 105
   10 4865
   18 1020
   52 2
   42 12
   37 22
   8 7374
   49 2})

(deftest assembly-test
  (is (= assembly-test-res
         (let [t (-> (opt-prng-xoro/make uuid-stub)
                     (sut/make 0.2))]
           (->> (repeat 200000 t)
                (mapv opt-distribution-prot/draw)
                frequencies)))))

(comment
  (require '[com.hypirion.clj-xchart :as c])
  (c/view (c/category-chart {"Values" assembly-test-res}
                            {:title "Exponential integer"
                             :series-order (->> assembly-test-res
                                                keys
                                                sort
                                                (map str))
                             :theme :ggplot2})))
