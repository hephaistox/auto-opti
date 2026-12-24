(ns auto-opti.tb-var-test
  "See `time_based.md` for explanations on the tests."
  (:require
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer [deftest is] :include-macros true])
   [auto-opti        :as-alias opti]
   [auto-opti.tb-var :as sut]))

(deftest tb-var-additive-contiguous-far-bucket-test
  (is (= 7
         (-> (sut/tb-var-additive-contiguous 0)
             (sut/measure 12 3)
             (sut/measure 12 4)
             (sut/get-measure 12)))
      "A measure far from the last one extends the storage"))

(deftest tb-var-additive-composition-test
  (is (= 0
         (-> (sut/tb-var-additive-deltas)
             (sut/get-measure 10))))
  (is (= -666
         (-> (sut/tb-var-additive-deltas -666)
             (sut/get-measure 10))))
  (is (= 3
         (-> (sut/tb-var-additive-deltas 3)
             sut/default)))
  (is (= 3
         (-> (sut/tb-var-latest-deltas)
             (sut/measure 10 3)
             (sut/get-measure 10))))
  (is (= 5
         (-> (sut/tb-var-additive-deltas)
             (sut/measure 10 3)
             (sut/measure 10 2)
             (sut/measure 11 4)
             (sut/get-measure 10))))
  (is (= [0 0 5 4 0 0]
         (-> (sut/tb-var-additive-deltas)
             (sut/measure 10 3)
             (sut/measure 10 2)
             (sut/measure 11 4)
             (sut/get-measures (range 8 14)))))
  (is (= [0 0 4 5 0 0]
         (-> (sut/tb-var-additive-deltas)
             (sut/measure 10 3)
             (sut/measure 10 2)
             (sut/measure 11 4)
             (sut/get-measures (reverse (range 8 14)))))))

(deftest tb-var-latest-test
  (is (= :foobar
         (-> (sut/tb-var-latest-deltas :foobar)
             (sut/measure 12 :a)
             (sut/get-measure 10))))
  (is (= [:foobar 3 3 3]
         (as-> (sut/tb-var-latest-deltas :foobar) tb-var
           (sut/measure tb-var 10 3)
           (mapv #(sut/get-measure tb-var %) [9 10 11 20]))))
  (is (= [:foobar 2 2 2]
         (as-> (sut/tb-var-latest-deltas :foobar) tb-var
           (sut/measure tb-var 10 3)
           (sut/measure tb-var 10 2)
           (mapv #(sut/get-measure tb-var %) [9 10 11 20]))))
  (is (= 2
         (-> (sut/tb-var-latest-deltas :foobar)
             (sut/measure 10 3)
             (sut/measure 10 2)
             (sut/get-measure 10)))))

(deftest tb-var-test
  (is (= [:foobar :foobar 2 4 4 4]
         (-> (sut/tb-var-latest-deltas :foobar)
             (sut/measure 10 3)
             (sut/measure 10 2)
             (sut/measure 11 4)
             (sut/get-measures (range 8 14)))))
  (is (= 3
         (-> (sut/tb-var-additive-deltas 3)
             (sut/measure 10 3)
             (sut/measure 10 2)
             (sut/measure 11 4)
             sut/default))))

(deftest aggregator-assembly-test
  (is (= 4
         (-> [#::opti{:start-bucket 0
                      :step 10}]
             sut/aggregator
             (sut/to-bucket-aggregate 40))))
  (is (nil? (sut/validate-aggregates [#::opti{:start-bucket 0
                                              :step 10}])))
  (is (some? (sut/validate-aggregates [#::opti{:step 10}])))
  (is (= [nil nil 0 0 0 0 0 1 1 1 1 1 nil nil]
         (let [agg (-> [#::opti{:start-bucket 10
                                :end-bucket 20
                                :step 5}]
                       sut/aggregator)]
           (mapv #(sut/to-bucket-aggregate agg %) (range 8 22)))))
  (is (= [0 1]
         (-> [#::opti{:start-bucket 10
                      :end-bucket 20
                      :step 5}]
             sut/aggregator
             (sut/to-bucket-aggregates (range 8 22)))))
  (is (= [nil 7 7 7 0 0]
         (let [tb-var-agg1 (-> [#::opti{:start-bucket 10
                                        :end-bucket 20
                                        :step 5}]
                               sut/aggregator
                               (sut/tb-var-aggregated (sut/tb-var-additive-deltas))
                               (sut/measure 10 3)
                               (sut/measure 14 4))]
           (mapv #(sut/get-measure tb-var-agg1 %) [9 10 11 14 15 16])))))

(deftest tb-var-aggregated-without-aggregator-test
  (is (nil? (sut/tb-var-aggregated (sut/aggregator [#::opti{:start-bucket 3
                                                            :end-bucket 3}])
                                   (sut/tb-var-additive-deltas)))
      "Refused aggregates build no variable")
  (is (nil? (sut/tb-var-aggregated (sut/aggregator [#::opti{:start-bucket 0
                                                            :step 7}])
                                   (sut/tb-var-additive-deltas "0")))
      "A refused variable is not aggregated"))

(deftest default-value-refused-test
  (doseq [build [sut/tb-var-additive-deltas
                 sut/tb-var-additive-contiguous
                 sut/tb-var-cumulative-deltas
                 sut/tb-var-cumulative-contiguous]
          default-value ["0" :zero nil [0]]]
    (is (nil? (build default-value)) "A default value that can't be added builds no variable"))
  (is (= ["should be a number"]
         (-> (sut/validate-default-value "0")
             (get-in [:default-value :error]))))
  (is (every? nil? (map sut/validate-default-value [0 -666 1.5]))))

(deftest tb-var-cumulative-test
  (doseq [tb [(sut/tb-var-cumulative-deltas)
              (sut/tb-var-cumulative-deltas 0)
              (sut/tb-var-cumulative-contiguous)
              (sut/tb-var-cumulative-contiguous 0)]]
    (let [tb (reduce (fn [tb [b d]] (sut/measure tb b d)) tb [[0 1] [2 1] [3 0]])]
      (is (= 0 (sut/default tb)))
      (is (= [1 1 2 2 2] (sut/get-measures tb (range 5))) "A running total, read at any bucket")
      (is (= 2 (sut/get-measure tb 1000))))))
