(ns auto-opti.problems.montecarlo-test
  (:require
   [auto-opti                     :as-alias opti]
   [auto-opti.maths               :as opt-maths]
   [auto-opti.prng                :as opt-prng]
   [auto-opti.proba-dist          :as opt-dstb]
   [auto-opti.problems.montecarlo :as sut]
   [auto-opti.sample              :as opt-sample]
   [auto-opti.seed                :as opt-seed]
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])))

(def seed #uuid "e85427c1-ed25-4ed4-9b11-52238d268265")

(deftest dart-test
  (let [{::sut/keys [x y distance in?]} (sut/dart seed 1.0)]
    (is (and (<= -1 x) (< x 1) (<= -1 y) (< y 1)) "In the square")
    (is (= distance (opt-maths/sqrt (+ (* x x) (* y y)))))
    (is (= in? (< distance 1)) "In the disk when closer than the radius"))
  (is (= (sut/dart seed 1.0) (sut/dart seed 1.0)) "Same seed, same dart")
  (let [{::sut/keys [x y in?]} (sut/dart seed 10)]
    (is (and (<= -10 x) (< x 10) (<= -10 y) (< y 10)) "In the square of the radius")
    (is (= in? (< (+ (* x x) (* y y)) 100))))
  (testing "The same draws as the uniform distribution of auto-opti on a generator of that seed"
    (let [d (opt-dstb/distribution #::opti{:dstb-name :uniform
                                           :seed seed
                                           :a -1
                                           :b 1})]
      (is (= [(opt-dstb/draw d) (opt-dstb/draw d)] ((juxt ::sut/x ::sut/y) (sut/dart seed 1.0)))))))

(deftest draw-dart-test
  (let [prng (opt-prng/prng #::opti{:seed seed})
        darts (repeatedly 3 #(sut/draw-dart prng -1.0 1.0))]
    (is (= (sut/dart seed 1.0) (first darts))
        "The first dart of a generator is the dart of its seed")
    (is (apply distinct? darts) "The generator advances")))

(deftest draw-in?-test
  (let [prng #(opt-prng/prng #::opti{:seed seed})
        draws (fn [f] (doall (repeatedly 1000 f)))
        dart-prng (prng)
        in-prng (prng)]
    (is (= (draws #(::sut/in? (sut/draw-dart dart-prng -10.0 10.0)))
           (draws #(sut/draw-in? in-prng -10.0 10.0)))
        "The same darts are in the disk, the generator advancing the same way")))

(deftest estimate-test
  (let [darts (map #(sut/dart (opt-seed/child seed %) 1.0) (range 10000))
        k (count (filter ::sut/in? darts))
        {:keys [mean ci]} (sut/estimate k 10000 opt-sample/z-95)]
    (is (= (/ (* 4.0 k) 10000) mean) "4 × k / n")
    (is (<= (first ci) opt-maths/PI (second ci)) "π in the confidence interval"))
  (is (nil? (:ci (sut/estimate 1 1 opt-sample/z-95))) "No interval for a single dart")
  (is (< (- (second (:ci (sut/estimate 78 100 3))) (first (:ci (sut/estimate 78 100 3))))
         (- (second (:ci (sut/estimate 78 100 4))) (first (:ci (sut/estimate 78 100 4)))))
      "A larger critical value, a larger interval"))
