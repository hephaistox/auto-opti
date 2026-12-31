(ns auto-opti.sample-test
  (:require
   [auto-opti.maths  :as opt-maths]
   [auto-opti.sample :as sut]
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])))

(deftest sampling-rounded-test
  (is (= {0 6
          10 4
          20 2
          30 3
          40 9
          50 4
          60 7
          70 4
          80 4
          90 2}
         (-> (concat
              [32 73 30 41 58 39 55 24 63 81 62 68 40 70 51 16]
              [6 10 16 45 57 69 78 4 64 83 63 70 80 7 69 13 0 42 7 99 84 6 48 46 94 44 41 21 43])
             (sut/freq 10)))))

(deftest average-test
  (testing "Empty set returns nil" (is (nil? (sut/average nil))) (is (nil? (sut/average []))))
  (testing "Simple average of a collection is found"
    (is (= 5 (sut/average [2 4 4 4 5 5 7 9])))
    (is (= 14 (sut/average [14])))
    (is (= 8 (sut/average [7 9])))
    (is (= 8.0 (sut/average [7.5 8.5]))))
  (testing "Simple Gauss sum is calculated"
    (let [n 1000000] (is (= (/ (inc n) 2) (sut/average (take n (iterate inc 1))))))))

(comment
  ;; To measure variance computation time
  (require '[criterium.core :as crit])
  (crit/bench (sut/variance (take 1000 (iterate inc 1))))
  ;
)

(deftest variance-test
  (testing "Empty" (is (nil? (sut/variance nil))) (is (nil? (sut/variance []))))
  (is (zero? (sut/variance [2])) "Singleton has a zero variance")
  (is (opt-maths/approx= 0.001 4.0 (sut/variance [2 4 4 4 5 5 7 9]))))

(deftest standard-deviation-test
  (testing "Empty set has no standard deviation"
    (is (nil? (sut/standard-deviation nil)))
    (is (nil? (sut/standard-deviation []))))
  (testing "Singleton has a zero stdev" (is (zero? (sut/standard-deviation [4]))))
  (testing "Simple example" (is (= 2.0 (sut/standard-deviation [2 4 4 4 5 5 7 9])))))

(deftest quantile-test
  (testing "An element at the rank is returned, whatever the order of the collection."
    (is (= 9.0 (sut/quantile [0 10 1 9 2 8 3 7 4 6 5] 0.9))))
  (testing "Between two elements, the value is interpolated."
    (is (opt-maths/approx= 9.1 (sut/quantile (range 1 11) 0.9) 1e-9))
    (is (= 15.0 (sut/quantile [1 10 20 1000] 0.5))))
  (testing "The bounds are the minimum and the maximum."
    (is (= [1.0 14.0] ((juxt #(sut/quantile % 0) #(sut/quantile % 1)) [14 1 7]))))
  (testing "A single element is all the quantiles." (is (= 14.0 (sut/quantile [14] 0.9))))
  (testing "Empty set returns nil"
    (is (nil? (sut/quantile nil 0.9)))
    (is (nil? (sut/quantile [] 0.9)))))

(deftest median-test
  (testing "Median of an odd number of doubles is the one in the middle."
    (is (= 14 (sut/median [1 10 14 17 2000]))))
  (testing "Median of an even number of numbers is the average of the two middle numbers."
    (is (= 15 (sut/median [1 10 20 1000]))))
  (testing "Empty set returns nil" (is (nil? (sut/median nil))) (is (nil? (sut/median [])))))

(deftest midrange-test
  (testing "Midrange is ok"
    (is (opt-maths/approx= 0.0001 50.0 (sut/midrange [2 98 13 10])))
    (is (opt-maths/approx= 0.0001 50.0 (sut/midrange [2 98])))
    (is (opt-maths/approx= 0.0001 50.0 (sut/midrange [2 nil 98])) "nil values are ignored"))
  (testing "Midrange is ok"
    (is (nil? (sut/midrange [])))
    (is (nil? (sut/midrange nil)))
    (is (= 10 (sut/midrange [10])))))

(comment
  ;; Performance measurements of benchmark function
  (crit/bench (sut/average (take 1000 (iterate inc 1))))
  (crit/report-result (crit/benchmark (sut/average (take 1000 (iterate inc 1))) {:verbose true}))
  ;
)

(deftest erf-test
  (is (= 1.0 (sut/erf 10)))
  (is (opt-maths/approx= 1e-15 0.0 (sut/erf 0)))
  (is (opt-maths/approx= 1e-12 0.8427007929497149 (sut/erf 1)) "erf(1), far below the 1.5e-7 error")
  (is (opt-maths/approx= 1e-12 -0.8427007929497149 (sut/erf -1)) "erf is odd"))

(defn- approx= [a b] (< (abs (- a b)) 1e-9))

(deftest critical-value-test
  (is (approx= 1.959963984540054 sut/z-95) "1.96 for a 95% interval")
  (is (approx= 2.5758293035489004 (sut/critical-value 0.01)) "2.58 for a 99% interval"))

(deftest aggregate-test
  (let [{:keys [n mean std-dev ci-half-width ci]
         :as agg}
        (sut/aggregate [1 2 3 4])]
    (is (= 4 n))
    (is (approx= 2.5 mean))
    (is (approx= 1.2909944487358056 std-dev) "Sample standard deviation, divided by n - 1")
    (is (approx= (/ (* sut/z-95 std-dev) 2) ci-half-width) "95% confidence interval")
    (is (= [(- mean ci-half-width) (+ mean ci-half-width)] ci))
    (is (not (contains? agg :m2)) "The sum of squared deviations stays inside"))
  (is (approx= (* 2 (:ci-half-width (sut/aggregate [1 2 3 4])))
               (:ci-half-width (sut/aggregate [1 2 3 4] (* 2 sut/z-95))))
      "The critical value is a parameter")
  (let [{:keys [n mean std-dev ci-half-width ci]} (sut/aggregate [3])]
    (is (= [1 3.0 0.0] [n mean std-dev]))
    (is (nil? ci-half-width) "No interval with a single value")
    (is (nil? ci)))
  (is (nil? (sut/aggregate [])) "No aggregate without value"))

(deftest convergence-test
  (let [values [0.5 1.5 -2 7 3.25]
        convergence (sut/convergence values)]
    (is (= (count values) (count convergence)) "One aggregate after each value")
    (is (= (map #(sut/aggregate (take % values)) (range 1 (inc (count values)))) convergence)
        "The aggregate after each value")
    (is (= (sut/aggregate values) (peek convergence)) "The last one is the aggregate")
    (is (= (:n (peek (sut/convergence values 3.0))) 5)))
  (is (= [] (sut/convergence [])))
  (is (= (dissoc (reduce sut/add-value {} [1 2 3 4]) :m2) (sut/aggregate [1 2 3 4]))
      "The running aggregate, one value at a time"))

(deftest proportion-test
  (doseq [[k n] [[8 10] [0 5] [5 5] [785 1000] [1 2]]]
    (let [{:keys [mean ci]} (sut/proportion k n 4)
          agg (sut/aggregate (concat (repeat k 4) (repeat (- n k) 0)))]
      (is (approx= (* 4.0 (/ k n)) mean) "scale × k / n")
      (is (approx= (:mean agg) mean) "The mean of the values, from the counts alone")
      (is (every? true? (map approx= (:ci agg) ci))
          "The interval of the values, from the counts alone")))
  (is (= {:mean 4.0
          :ci nil}
         (sut/proportion 1 1 4))
      "No interval for a single trial")
  (is (= {:mean 0.0
          :ci nil}
         (sut/proportion 0 1 4)))
  (let [half #(- (second (:ci %)) (:mean %))]
    (is (approx= (* 2 (half (sut/proportion 8 10 4))) (half (sut/proportion 8 10 4 (* 2 sut/z-95))))
        "The critical value is a parameter")))
