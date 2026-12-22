(ns auto-opti.proba-dist.impl.normal-test
  (:require
   [auto-opti.maths                  :as opt-maths]
   [auto-opti.prng.impl.xoroshiro128 :as opt-prng-xoro]
   [auto-opti.proba-dist             :as opt-dstb]
   [auto-opti.proba-dist.impl.normal :as sut]
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer [deftest is] :include-macros true])))

(def uuid-stub #uuid "760c96be-38e4-451f-92ad-674b27121298")

(deftest draw-test
  (is (= 8.608955444981957
         (-> (opt-prng-xoro/make uuid-stub)
             (sut/make 2.0 3.0)
             opt-dstb/draw))
      "Draw returns a double"))

(deftest median-test
  (is (= 2.0
         (-> (opt-prng-xoro/make uuid-stub)
             (sut/make 2.0 3.0)
             opt-dstb/median))
      "The median of a normal distribution is its mean"))

(deftest cumulative-test
  (is (opt-maths/approx= 0.0001
                         (-> (opt-prng-xoro/make uuid-stub)
                             (sut/make 2.0 3.0)
                             (opt-dstb/cumulative 0.4))
                         0.2969)
      "Cumulative"))

(deftest minimun-test
  (is (-> (opt-prng-xoro/make uuid-stub)
          (sut/make 2.0 3.0)
          opt-dstb/minimum
          opt-maths/infinite?)
      "Minimum"))

(deftest maximun-test
  (is (-> (opt-prng-xoro/make uuid-stub)
          (sut/make 2.0 3.0)
          opt-dstb/maximum
          opt-maths/infinite?)
      "Maximum"))

(deftest quantile-test
  (is (double? (-> (opt-prng-xoro/make uuid-stub)
                   (sut/make 2.0 3.0)
                   (opt-dstb/quantile 0.3)))
      "Quantile"))

(def assembly-test-res
  {192 8
   193 20
   194 99
   195 347
   196 890
   197 1804
   198 2989
   199 3849
   200 3868
   201 2971
   202 1815
   203 867
   204 339
   205 109
   206 20
   207 5})

(deftest assembly-test
  (is (= assembly-test-res
         (let [t (-> (opt-prng-xoro/make uuid-stub)
                     (sut/make 200 2.0))]
           (->> (repeat 20000 t)
                (mapv #(int (opt-dstb/draw %)))
                frequencies)))))

(comment
  (require '[com.hypirion.clj-xchart :as c])
  (c/view (c/category-chart {"Values" assembly-test-res}
                            {:title "Normal"
                             :series-order (->> assembly-test-res
                                                keys
                                                sort
                                                (map str))
                             :theme :ggplot2})))

;; ********************************************************************************
;; Normal Integer
;; ********************************************************************************

(deftest draw-integer-test
  (is (= 8
         (-> (opt-prng-xoro/make uuid-stub)
             (sut/make-integer 2.0 3.0)
             opt-dstb/draw))
      "Draw returns an integer"))

(deftest median-integer-test
  (is (= 2.0
         (-> (opt-prng-xoro/make uuid-stub)
             (sut/make-integer 2.0 3.0)
             opt-dstb/median))
      "The median of a normal distribution is its mean"))

(deftest cumulative-integer-test
  (is (opt-maths/approx= 0.0001
                         (-> (opt-prng-xoro/make uuid-stub)
                             (sut/make-integer 2.0 3.0)
                             (opt-dstb/cumulative 3))
                         0.6305)
      "Cumulative"))

(deftest minimun-integer-test
  (is (-> (opt-prng-xoro/make uuid-stub)
          (sut/make-integer 2.0 3.0)
          opt-dstb/minimum
          opt-maths/infinite?)
      "Minimum"))

(deftest maximun-integer-test
  (is (-> (opt-prng-xoro/make uuid-stub)
          (sut/make-integer 2.0 3.0)
          opt-dstb/maximum
          opt-maths/infinite?)
      "Maximum"))

(deftest quantile-integer-test
  (is (integer? (-> (opt-prng-xoro/make uuid-stub)
                    (sut/make-integer 2.0 3.0)
                    (opt-dstb/quantile 0.4)))
      "Quantile"))

(def assembly-integer-test-res
  {192 8
   193 20
   194 99
   195 347
   196 890
   197 1804
   198 2989
   199 3849
   200 3868
   201 2971
   202 1815
   203 867
   204 339
   205 109
   206 20
   207 5})

(deftest assembly-integer-test
  (is (= assembly-integer-test-res
         (let [t (-> (opt-prng-xoro/make uuid-stub)
                     (sut/make-integer 200 2.0))]
           (->> (repeat 20000 t)
                (mapv #(int (opt-dstb/draw %)))
                frequencies)))))

(comment
  (c/view (c/category-chart {"Values" assembly-integer-test-res}
                            {:title "Normal"
                             :series-order (->> assembly-integer-test-res
                                                keys
                                                sort
                                                (map str))
                             :theme :ggplot2})))
