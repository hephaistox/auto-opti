(ns auto-opti.tb-var.impl.var-filtered-test
  (:require
   [auto-opti                       :as-alias opti]
   [auto-opti.tb-var                :as sut]
   [clojure.test.check.clojure-test :refer [defspec]]
   [clojure.test.check.generators   :as gen]
   [clojure.test.check.properties   :as prop]
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])))

(defn- measured
  [tb-var measures]
  (reduce (fn [tb-var [bucket value]] (sut/measure tb-var bucket value)) tb-var measures))

(def ^:private scores [[2 67] [5 70] [7 80] [8 93]])

(def ^:private level (measured (sut/tb-var-latest-appended) scores))

(def ^:private count-scores (measured (sut/tb-var-cumulative-appended) (map #(assoc % 1 1) scores)))

(defn- over [tb-var from to] (sut/get-measures (sut/tb-var-filtered tb-var from to) (range 10)))

(deftest level-test
  (testing "The value at the beginning of the period is the one measured before it"
    (is (= [nil nil nil nil nil nil 70 80 93 93] (over level 6 nil))))
  (is (= [nil nil 67 67 67 70 nil nil nil nil] (over level nil 6)))
  (is (= [nil nil nil 67 67 70 70 80 nil nil] (over level 3 8)))
  (is (= (sut/get-measures level (range 10)) (over level nil nil)) "No bound, no limit"))

(deftest running-total-test
  (testing "The total starts again at the beginning of the period"
    (is (= [nil nil nil nil nil nil 0 1 2 2] (over count-scores 6 nil)))
    (is (= [nil nil nil 0 0 1 1 2 nil nil] (over count-scores 3 8))))
  (is (= [0 0 1 1 1 2 nil nil nil nil] (over count-scores nil 6)))
  (is (= [nil nil nil 10 10 80]
         (-> (measured (sut/tb-var-cumulative-appended 10) scores)
             (sut/tb-var-filtered 3 nil)
             (sut/get-measures (range 6))))
      "Again from its default value"))

(deftest aggregated-running-total-test
  (let [by-3 (fn [aggregates]
               (-> (sut/tb-var-aggregated (sut/aggregator aggregates)
                                          (sut/tb-var-cumulative-deltas))
                   (measured [[0 1] [3 10] [4 10] [7 100]])))
        weekly (by-3 [#::opti{:start-bucket 0
                              :step 3}])]
    (is (= [1 1 1 21 21 21 121 121 121 121] (mapv #(sut/get-measure weekly %) (range 10))))
    (is (= [nil nil nil 20 20 20 120 120 120 120] (over weekly 3 nil))
        "The total starts again at the beginning of the period")
    (is
     (= [nil nil nil nil 20 20 120 120 120 120] (over weekly 4 nil))
     "The aggregate where the period begins is counted whole, as its measures are not told apart")
    (is (= (over weekly 4 nil) (over (sut/tb-var-filtered weekly 3 nil) 4 nil))
        "The same through two periods")
    (is (= [nil nil nil nil nil 100 100 100]
           (mapv #(sut/get-measure (sut/tb-var-filtered (by-3 [#::opti{:start-bucket 0
                                                                       :end-bucket 5}
                                                               #::opti{:start-bucket 7}])
                                                        6
                                                        nil)
                                   %)
                 (range 2 10)))
        "A period beginning out of any aggregate starts again at the next one")
    (is (= [nil nil] [(sut/total weekly 0 9) (sut/stays weekly 0 9)]) "Not known")))

(deftest measure-test
  (is (= [nil nil nil 1 1 7 7]
         (-> (sut/tb-var-latest-appended)
             (sut/tb-var-filtered 3 nil)
             (measured [[1 1] [5 7]])
             (sut/get-measures (range 7))))
      "A measure before the period is kept"))

(deftest readings-test
  (is (= [73.42857142857143 81.0 nil]
         [(sut/mean level 0 9)
          (sut/mean (sut/tb-var-filtered level 6 nil) 0 9)
          (sut/mean (sut/tb-var-filtered level nil 2) 0 9)])
      "Each value counts as long as it lasts")
  (is (= [4 2]
         [(sut/total count-scores 0 10) (sut/total (sut/tb-var-filtered count-scores 6 nil) 0 10)])
      "What is measured")
  (is (= [514 243 nil]
         [(sut/total level 0 9)
          (sut/total (sut/tb-var-filtered level 6 nil) 0 9)
          (sut/total level 0 2)])
      "The level at each bucket, unknown before its first value")
  (is (= [7 3] [(sut/duration level 0 9) (sut/duration (sut/tb-var-filtered level 6 nil) 0 9)])))

(deftest stays-test
  (let [queue (measured (sut/tb-var-latest-appended)
                        [[2 [:a]] [3 [:a :b]] [4 [:a :a :b]] [6 [:a :b]] [8 [:a]]])]
    (is (= [{:key :a
             :from 2
             :to 6}
            {:key :b
             :from 3
             :to 8}]
           (sut/stays queue 0 10))
        "The first stay begun is the first one ended, the second one of `:a` is not over")
    (is (= [{:key :b
             :from 3
             :to 8}]
           (sut/stays (sut/tb-var-filtered queue 3 nil) 0 10))
        "A stay begun before the period is ignored")
    (is (= [] (sut/stays (sut/tb-var-filtered queue 3 8) 0 10)) "One not ended in the period too")
    (is (= [nil nil]
           [(sut/stays (sut/tb-var-cumulative-appended) 0 10)
            (sut/stays (sut/tb-var-additive-deltas) 0 10)]))))

(deftest refused-test
  (is (= [nil nil nil nil]
         [(sut/validate-period 3 8)
          (sut/validate-period 3 nil)
          (sut/validate-period nil 8)
          (sut/validate-period nil nil)]))
  (is (= [:empty-period :empty-period]
         (map (comp :error (partial apply sut/validate-period)) [[3 3] [8 3]])))
  (is (= [[:from] [:to]]
         (map (comp vec keys :error (partial apply sut/validate-period)) [[-1 3] [nil "8"]])))
  (is (= [nil nil] [(sut/tb-var-filtered level 8 3) (sut/tb-var-filtered nil 3 8)])))

(def ^:private builders
  [sut/tb-var-additive-deltas
   sut/tb-var-additive-contiguous
   sut/tb-var-latest-deltas
   sut/tb-var-latest-contiguous
   sut/tb-var-latest-appended
   sut/tb-var-cumulative-deltas
   sut/tb-var-cumulative-contiguous
   sut/tb-var-cumulative-appended
   #(sut/tb-var-aggregated (sut/aggregator [#::opti{:start-bucket 2
                                                    :step 3}])
                           (sut/tb-var-latest-deltas %))])

(defn- level? [build] (contains? (set (take 3 (drop 2 builders))) build))

(def ^:private gen-measures (gen/vector (gen/tuple (gen/choose 0 20) (gen/choose -9 9)) 0 12))
(def ^:private gen-bound (gen/one-of [(gen/return nil) (gen/choose 0 22)]))
(def ^:private gen-period
  (gen/such-that (fn [[from to]] (nil? (sut/validate-period from to)))
                 (gen/tuple gen-bound gen-bound)
                 100))

(defspec readings-are-computed-bucket-by-bucket-test
         1000
         (prop/for-all
          [build
           (gen/elements builders)
           default
           (gen/elements [0 4])
           measures
           gen-measures
           periods
           (gen/vector gen-period 0 3)
           from
           (gen/choose 0 20)
           to
           (gen/choose 0 24)]
          (let [tb-var (reduce (fn [tb-var [from to]] (sut/tb-var-filtered tb-var from to))
                               (measured (build default) measures)
                               periods)
                values (keep #(sut/get-measure tb-var %) (range from to))]
            (and (= (count values) (sut/duration tb-var from to))
                 (or (not (level? build))
                     (= (when (seq values) (reduce + values)) (sut/total tb-var from to)))
                 (= (when (seq values) (double (/ (reduce + values) (count values))))
                    (sut/mean tb-var from to))))))

(defspec a-running-total-seen-from-a-bucket-ignores-the-measures-before-it-test
         1000
         (prop/for-all [build
                        (gen/elements (drop 5 (take 8 builders)))
                        default
                        (gen/elements [0 4])
                        measures
                        gen-measures
                        [from to]
                        gen-period
                        period2
                        gen-period]
                       (let [kept (filter (fn [[bucket]] (<= (or from 0) bucket)) measures)
                             see (fn [tb-var [from to]] (sut/tb-var-filtered tb-var from to))
                             from2 (max (or from 0) (or (first period2) 0))
                             seen (-> (measured (build default) measures)
                                      (see [from to])
                                      (see period2))]
                         (and (= (over (measured (build default) kept) from to)
                                 (over (measured (build default) measures) from to))
                              (every? (fn [bucket]
                                        (let [value (sut/get-measure seen bucket)]
                                          (or (nil? value)
                                              (= value
                                                 (reduce +
                                                         default
                                                         (keep (fn [[b v]]
                                                                 (when (<= from2 b bucket) v))
                                                               measures))))))
                                      (range 24))))))

(defspec
 stays-are-computed-bucket-by-bucket-test
 1000
 (prop/for-all
  [build
   (gen/elements (take 3 (drop 2 builders)))
   measures
   (gen/vector (gen/tuple (gen/choose 0 20) (gen/vector-distinct (gen/elements [:a :b :c]))) 0 12)
   [from to]
   gen-period]
  (let [queue (measured (build nil) measures)
        there? (fn [k bucket] (contains? (set (sut/get-measure queue bucket)) k))]
    (= (set (for [k [:a :b :c]
                  begin (range (or from 0) (or to 24))
                  :when (and (there? k begin) (not (there? k (dec begin))))
                  :let [end (first (remove (partial there? k) (range begin 24)))]
                  :when (and end (< end (or to 24)))]
              {:key k
               :from begin
               :to end}))
       (set (sut/stays (sut/tb-var-filtered queue from to) 0 24))))))
