(ns auto-opti.properties-test
  "Tests by property, on generated inputs, of the requirements whose statement holds for any input, of the
  invariants of the domain model and of the round trips of the code (socle:REQ-STR-001). Each test names what it checks."
  (:require
   [auto-opti                       :as-alias opti]
   [auto-opti.crit-comp             :as opt-crit-comp]
   [auto-opti.crit-eval             :as opt-crit-eval]
   [auto-opti.maths                 :as opt-maths]
   [auto-opti.maths.gamma           :as opt-gamma]
   [auto-opti.maths.weighted-sum    :as opt-weighted-sum]
   [auto-opti.prng                  :as opt-prng]
   [auto-opti.proba-dist            :as opt-dstb]
   [auto-opti.problems.montecarlo   :as opt-montecarlo]
   [auto-opti.random-value          :as opt-random-value]
   [auto-opti.rep                   :as opt-rep]
   [auto-opti.sample                :as opt-sample]
   [auto-opti.seed                  :as opt-seed]
   [auto-opti.tb-var                :as opt-tb-var]
   [clojure.test.check.clojure-test :refer [defspec]]
   [clojure.test.check.generators   :as gen]
   [clojure.test.check.properties   :as prop]))

;; ********************************************************************************
;; Generators and helpers
;; ********************************************************************************

(defn- gen-double
  "A finite double of `[min; max]`."
  [min max]
  (gen/double* {:min min
                :max max
                :infinite? false
                :NaN? false}))

(def gen-number "An integer or a double." (gen/one-of [gen/small-integer (gen-double -1e3 1e3)]))

(def gen-numbers "At least one number." (gen/not-empty (gen/vector gen-number)))

(def gen-probability "A probability away from 0 and 1." (gen-double 0.001 0.999))

(def gen-positive "A strictly positive double." (gen-double 0.1 20.0))

(def gen-not-positive "Not a strictly positive number." (gen/elements [0 -1 -0.5 nil "1"]))

(def gen-interval
  "`[a b]`, integers, `a` < `b`."
  (gen/let [a (gen/choose -1000 1000) width (gen/choose 1 1000)] [a (+ a width)]))

(def gen-prng-name
  "The names of the generators with a seed."
  (gen/elements [:xoroshiro128 :fastest]))

(defn- prng
  ([seed] (prng :xoroshiro128 seed))
  ([prng-name seed]
   (opt-prng/prng #::opti{:prng-name prng-name
                          :seed seed})))

(defn- close?
  "Equal up to a relative error of 1e-9, absolute below 1."
  [x y]
  (<= (opt-maths/abs (- (double x) (double y)))
      (* 1e-9 (max 1.0 (opt-maths/abs (double x)) (opt-maths/abs (double y))))))

(defn- sum [coll] (reduce + 0 coll))

;; ********************************************************************************
;; Generators of pseudo random numbers
;; ********************************************************************************

(defspec req-prn-011-012-015-draws-in-bounds-test
         200
         (prop/for-all
          [prng-name gen-prng-name seed gen/uuid [a b] gen-interval n (gen/choose 0 20)]
          (let [g (prng prng-name seed)
                ints (opt-prng/as-ints g n a b)
                doubles (opt-prng/as-doubles g n a b)]
            (and (= n (count ints) (count doubles))
                 (every? int? ints)
                 (every? #(and (<= a %) (< % b)) (concat ints doubles))))))

(defspec req-prn-013-missing-bound-draws-nothing-test
         100
         (prop/for-all [prng-name gen-prng-name seed gen/uuid [a b] gen-interval]
                       (let [g (prng prng-name seed)]
                         (and (nil? (opt-prng/as-int g nil b))
                              (nil? (opt-prng/as-double g a nil))
                              (nil? (opt-prng/as-ints g nil a b))
                              (= (opt-prng/as-int (prng prng-name seed) a b)
                                 (opt-prng/as-int g a b))))))

(defspec req-prn-016-017-018-026-replay-test
         200
         (prop/for-all [prng-name gen-prng-name seed gen/uuid skipped (gen/choose 0 20)]
                       (let [draws #(vec (opt-prng/as-ints % 10 0 1000000))
                             expected (draws (prng prng-name seed))
                             g (prng prng-name seed)
                             _ (dorun (opt-prng/as-ints g skipped 0 10))
                             copied (opt-prng/copy g)]
                         (and (= seed (opt-prng/uuid-seed g))
                              (= expected (draws (opt-prng/from-seed g)))
                              (= (draws copied) (draws g))
                              (= expected (draws (opt-prng/reset g)))))))

(defspec req-prn-020-different-seeds-different-draws-test
         200
         (prop/for-all
          [prng-name gen-prng-name [seed1 seed2] (gen/vector-distinct gen/uuid {:num-elements 2})]
          (not= (vec (opt-prng/as-doubles (prng prng-name seed1) 4 0 1))
                (vec (opt-prng/as-doubles (prng prng-name seed2) 4 0 1)))))

(defspec req-prn-025-stateless-draws-as-stateful-test
         100
         (prop/for-all [seed gen/uuid n (gen/choose 1 10)]
                       (= (vec (opt-prng/as-doubles (prng seed) n -1 1))
                          (->> (opt-prng/prng #::opti{:stateless? true
                                                      :seed seed})
                               (vector nil)
                               (iterate (fn [[_ g]] (opt-prng/draw-double g -1 1)))
                               rest
                               (take n)
                               (mapv first)))))

(defspec req-prn-021-no-seed-gives-a-null-state-test
         100
         (prop/for-all [prng-name
                        gen-prng-name
                        seed
                        (gen/one-of [(gen/return #uuid "00000000-0000-0000-0000-000000000000")
                                     gen/uuid])]
                       ;; A null state draws nothing but 0
                       (some pos? (opt-prng/as-doubles (prng prng-name seed) 4 0 1))))

(defspec req-mat-011-long-to-unit-double-test
         200
         (prop/for-all [seed gen/uuid]
                       (every? #(let [x (opt-maths/long->unit-double %)] (and (<= 0 x) (< x 1)))
                               (opt-seed/halves seed))))

;; ********************************************************************************
;; Seeds by address
;; ********************************************************************************

(defspec seed-halves-round-trip-test
         200
         (prop/for-all [seed gen/uuid]
                       (= seed (apply opt-seed/from-halves (opt-seed/halves seed)))))

(def ^:private gen-address (gen/vector (gen/one-of [gen/nat gen/keyword gen/keyword-ns]) 0 4))

(defspec req-gra-001-002-seed-at-address-test
         200
         (prop/for-all [seed gen/uuid address1 gen-address address2 gen-address]
                       (let [at (opt-seed/at-address seed (concat address1 address2))]
                         (and (uuid? at)
                              (= at
                                 (-> seed
                                     (opt-seed/at-address address1)
                                     (opt-seed/at-address address2)))
                              (or (= address1 address2)
                                  (not= (opt-seed/at-address seed address1)
                                        (opt-seed/at-address seed address2)))))))

;; ********************************************************************************
;; Distributions
;; ********************************************************************************

(def ^:private domains
  "For each distribution, a generator of each of its parameters, in its domain and out of it."
  (let [positive [gen-positive gen-not-positive]
        natural+ [(gen/choose 1 20) (gen/elements [0 -1 nil 1.5])]
        location [gen-number (gen/elements [nil "0"])]
        probability [(gen-double 0.0 1.0) (gen/elements [-0.1 1.1 nil])]
        alphas [(gen/not-empty (gen/vector gen-positive 1 5))
                (gen/elements [[] nil [0 0] [1 -1] [nil]])]]
    {:bernoulli {::opti/p probability}
     :beta {::opti/alpha positive
            ::opti/beta positive}
     :beta-binomial {::opti/n natural+
                     ::opti/alpha positive
                     ::opti/beta positive}
     :binomial {::opti/n [(gen/choose 0 20) (gen/elements [-1 nil 1.5])]
                ::opti/p probability}
     :categorical {::opti/category-probabilities [(gen/fmap #(zipmap [:a :b :c :d] %)
                                                            (gen/vector gen-positive 1 4))
                                                  (gen/elements [{:a -1}
                                                                 {:a 1
                                                                  :b nil}])]}
     :cauchy {::opti/location location
              ::opti/scale positive}
     :chi-squared {::opti/k natural+}
     :dirichlet {::opti/alphas alphas}
     :dirichlet-multinomial {::opti/n natural+
                             ::opti/alphas alphas}
     :exponential {::opti/rate positive}
     :exponential-integer {::opti/rate positive}
     :f {::opti/d1 positive
         ::opti/d2 positive}
     :gamma {::opti/shape positive
             ::opti/scale positive}
     :log-normal {::opti/location [(gen-double -3.0 3.0) (gen/return nil)]
                  ::opti/scale [(gen-double 0.1 2.0) gen-not-positive]}
     :multinomial {::opti/n natural+
                   ::opti/probs [(gen/fmap (fn [weights] (mapv #(/ % (sum weights)) weights))
                                           (gen/vector gen-positive 1 5))
                                 (gen/elements [[0.4 0.7] [0.5] [1.5 -0.5] []])]}
     :normal {::opti/location location
              ::opti/scale positive}
     :normal-integer {::opti/location location
                      ::opti/scale positive}
     :pareto {::opti/scale positive
              ::opti/shape positive}
     :poisson {::opti/lambda positive}
     :t {::opti/v positive}
     :uniform {::opti/a [(gen/choose -1000 0) (gen/elements [1001 1002.5 nil])]
               ::opti/b [(gen/choose 1 1000) (gen/elements [-1000 -1001.5 nil])]}
     :uniform-int {::opti/a [(gen/choose -1000 0) (gen/elements [1001 0.5 nil])]
                   ::opti/b [(gen/choose 1 1000) (gen/elements [-1000 1.5 nil])]}
     :weibull {::opti/shape positive
               ::opti/scale positive}}))

(defn- gen-params
  "The parameters of `dstb-name`, all in their domain but `out-of-domain`, if any."
  [dstb-name out-of-domain]
  (->> (get domains dstb-name)
       (mapcat (fn [[k [valid invalid]]] [k (if (= k out-of-domain) invalid valid)]))
       (apply gen/hash-map ::opti/dstb-name (gen/return dstb-name) ::opti/seed gen/uuid)))

(def gen-valid-params (gen/bind (gen/elements (keys domains)) #(gen-params % nil)))

(def gen-invalid-params
  "The parameters of a distribution and the name of the one out of its domain."
  (gen/bind (gen/elements (for [[dstb-name params] domains param (keys params)] [dstb-name param]))
            (fn [[dstb-name param]] (gen/tuple (gen-params dstb-name param) (gen/return param)))))

(def ^:private vector-draws
  "The distributions whose draw is a vector."
  #{:dirichlet :dirichlet-multinomial :multinomial})

(defspec req-loi-007-011-in-domain-is-built-test
         300
         (prop/for-all [params gen-valid-params] (nil? (opt-dstb/valid-distribution params))))

(defspec req-loi-011-domain-invariants-out-of-domain-is-refused-test
         ;; The invariants of the value `Loi`: bernoulliP, betaPositive, betaBinomialPositive, binomialValide,
         ;; cauchyEchelle, chiSquaredK, fPositive, gammaPositive, logNormalEchelle, multinomialN, paretoPositive,
         ;; poissonLambda, tV, uniformBornes, weibullPositive, normaleEchelle, exponentiellePositive
         500
         ;; The parameter refused is told, and no other, but for two bounds, refused together by the greatest
         (prop/for-all [[params refused] gen-invalid-params]
                       (let [problem (opt-dstb/valid-distribution params)
                             told (set (keys (get-in problem [:params :error])))]
                         (and (= {:error :out-of-domain
                                  :dstb-name (::opti/dstb-name params)}
                                 (dissoc problem :params))
                              (or (= #{refused} told)
                                  (and (number? (refused params)) (= #{::opti/b} told)))))))

(defspec req-loi-008-019-draws-between-minimum-and-maximum-test
         300
         (prop/for-all [params
                        (gen/bind (gen/elements (remove (conj vector-draws :bernoulli :categorical)
                                                        (keys domains)))
                                  #(gen-params % nil))]
                       (let [d (opt-dstb/distribution params)
                             draws (opt-dstb/draws d 5)]
                         (and (= 5 (count draws))
                              (every? #(<= (opt-dstb/minimum d) % (opt-dstb/maximum d)) draws)))))

(defspec req-loi-009-nfr-005-same-seed-same-draws-test
         200
         (prop/for-all [params gen-valid-params]
                       (= (vec (opt-dstb/draws (opt-dstb/distribution params) 3))
                          (vec (opt-dstb/draws (opt-dstb/distribution params) 3)))))

(defspec req-loi-008-012-014-016-cumulative-of-quantile-test
         300
         (prop/for-all [params
                        (gen/bind (gen/elements [:uniform :normal :exponential])
                                  #(gen-params % nil))
                        p1
                        gen-probability
                        p2
                        gen-probability]
                       (let [d (opt-dstb/distribution params)
                             q #(opt-dstb/quantile d %)]
                         (and (close? p1 (opt-dstb/cumulative d (q p1)))
                              (close? (opt-dstb/median d) (q 0.5))
                              (= (compare p1 p2) (compare (q p1) (q p2)))))))

(defspec req-loi-008-cumulative-of-quantile-of-kixi-stats-test
         ;; 1e-6: the precision of the incomplete beta function. `t` is computed by kixi-stats, less precise below 1. The
         ;; quantiles of `beta` below 0.5 are so close to 1 that two neighbour doubles have distinct probabilities
         300
         (prop/for-all
          [params
           (gen/such-that (fn [{::opti/keys [dstb-name v beta]}]
                            (case dstb-name
                              :t (<= 1 v)
                              :beta (<= 0.5 beta)
                              true))
                          (gen/bind
                           (gen/elements
                            [:beta :cauchy :chi-squared :f :gamma :log-normal :pareto :t :weibull])
                           #(gen-params % nil))
                          100)
           p
           gen-probability]
          (let [d (opt-dstb/distribution params)]
            (and (opt-maths/approx= 1e-6 p (opt-dstb/cumulative d (opt-dstb/quantile d p)))
                 (= (opt-dstb/median d) (opt-dstb/quantile d 0.5))
                 (= (opt-dstb/minimum d) (opt-dstb/quantile d 0))
                 (= (opt-dstb/maximum d) (opt-dstb/quantile d 1))))))

(defspec req-loi-008-quantile-of-integers-is-the-first-reaching-the-probability-test
         300
         (prop/for-all
          [params
           (gen/bind
            (gen/elements
             [:beta-binomial :binomial :exponential-integer :normal-integer :poisson :uniform-int])
            #(gen-params % nil))
           p
           gen-probability]
          (let [d (opt-dstb/distribution params)
                q (opt-dstb/quantile d p)]
            (and (int? q)
                 (<= p (opt-dstb/cumulative d q))
                 (< (opt-dstb/cumulative d (dec q)) p)
                 (= (opt-dstb/median d) (opt-dstb/quantile d 0.5))))))

(defspec req-loi-008-cumulative-of-integers-counts-the-draws-test
         ;; 2000 draws: six standard deviations at most, 0.067
         50
         (prop/for-all [params
                        (gen/bind (gen/elements [:exponential-integer :normal-integer :uniform-int])
                                  #(gen-params % nil))
                        p
                        gen-probability]
                       (let [d (opt-dstb/distribution params)
                             q (opt-dstb/quantile d p)
                             drawn (count (filter #(<= % q) (opt-dstb/draws d 2000)))]
                         (< (abs (- (/ drawn 2000.0) (opt-dstb/cumulative d q))) 0.07))))

(defspec req-loi-013-uniform-int-draws-integers-test
         200
         (prop/for-all [seed gen/uuid [a b] gen-interval]
                       (->> (opt-dstb/draws (opt-dstb/distribution #::opti{:dstb-name :uniform-int
                                                                           :seed seed
                                                                           :a a
                                                                           :b b})
                                            10)
                            (every? #(and (int? %) (<= a %) (< % b))))))

(defspec req-loi-015-normal-integer-truncates-normal-test
         200
         (prop/for-all [params (gen-params :normal nil)]
                       (= (mapv int (opt-dstb/draws (opt-dstb/distribution params) 5))
                          (vec (opt-dstb/draws (opt-dstb/distribution
                                                (assoc params ::opti/dstb-name :normal-integer))
                                               5)))))

(defspec
 req-loi-017-018-categories-of-positive-weight-only-test
 200
 (prop/for-all
  [seed gen/uuid weights (gen/map gen/keyword (gen/elements [0 0 0.5 1 3]) {:max-elements 5})]
  (let [draws (opt-dstb/draws (opt-dstb/distribution #::opti{:dstb-name :categorical
                                                             :seed seed
                                                             :category-probabilities weights})
                              10)]
    (if (every? zero? (vals weights)) (every? nil? draws) (every? #(pos? (get weights %)) draws)))))

(defspec req-loi-020-021-summary-and-critical-value-test
         200
         (prop/for-all
          [params
           (gen/bind (gen/elements [:uniform :normal :exponential]) #(gen-params % nil))
           alpha
           gen-probability]
          (let [d (opt-dstb/distribution params)
                {:keys [q1 median q3 iqr]
                 :as summary}
                (opt-dstb/summary d)]
            (and (<= (:min summary) q1 median q3 (:max summary))
                 (= iqr (- q3 q1) (opt-dstb/iqr d))
                 (= (opt-dstb/critical-value d alpha) (opt-dstb/quantile d (- 1 (* 0.5 alpha))))
                 (= (opt-dstb/critical-value d alpha :<) (opt-dstb/quantile d alpha))
                 (= (opt-dstb/critical-value d alpha :>) (opt-dstb/quantile d (- 1 alpha)))))))

(defspec req-ech-010-critical-value-of-the-normal-law-test
         200
         (prop/for-all [alpha gen-probability]
                       (= (opt-sample/critical-value alpha)
                          (opt-dstb/critical-value (opt-dstb/distribution #::opti{:dstb-name :normal
                                                                                  :location 0
                                                                                  :scale 1})
                                                   alpha))))

(defspec req-loi-022-litteral-ou-loi-test
         ;; Invariants litteralOuLoi and nombreOuCategorie
         200
         (prop/for-all
          [params gen-valid-params literal (gen/one-of [gen-number gen/keyword gen/string])]
          (let [drawn (opt-random-value/random-value params)
                dstb-name (::opti/dstb-name params)
                value (opt-random-value/value drawn)]
            (and (= literal (opt-random-value/value (opt-random-value/random-value literal)))
                 (= value (opt-dstb/draw (opt-dstb/distribution params)))
                 (cond
                   (= :categorical dstb-name) (keyword? value)
                   (= :bernoulli dstb-name) (boolean? value)
                   (vector-draws dstb-name) (every? number? value)
                   :else (number? value))))))

;; ********************************************************************************
;; Samples
;; ********************************************************************************

(defspec req-ech-001-to-005-summary-of-a-sample-test
         200
         (prop/for-all
          [coll gen-numbers]
          (let [[lo hi] [(apply min coll) (apply max coll)]
                average (opt-sample/average coll)
                ordered (sort coll)
                n (count coll)]
            (and (close? (* n average) (sum coll))
                 (< (opt-maths/abs (- (opt-sample/variance coll)
                                      (/ (sum (map #(opt-maths/square (- % average)) coll)) n)))
                    1e-6)
                 (close? (opt-sample/median coll)
                         (/ (+ (nth ordered (quot (dec n) 2)) (nth ordered (quot n 2))) 2.0))
                 (close? (opt-sample/midrange coll) (/ (+ lo hi) 2.0))))))

(defspec req-ech-013-quantile-of-a-sample-test
         200
         (prop/for-all [coll gen-numbers q gen-probability q2 gen-probability]
                       (let [value (opt-sample/quantile coll q)]
                         (and (<= (- (apply min coll) 1e-9) value (+ (apply max coll) 1e-9))
                              (close? (opt-sample/median coll) (opt-sample/quantile coll 0.5))
                              (or (< q2 q) (<= (- value 1e-9) (opt-sample/quantile coll q2)))))))

(defspec req-ech-006-frequencies-count-each-value-once-test
         200
         (prop/for-all [coll (gen/vector (gen/choose 0 1000)) width (gen/choose 1 50)]
                       (let [freqs (opt-sample/freq coll width)]
                         (and (= (count coll) (sum (vals freqs)))
                              (every?
                               (fn [[low n]]
                                 (= n (count (filter #(and (<= low %) (< % (+ low width))) coll))))
                               freqs)))))

(defspec req-ech-008-009-011-online-aggregate-test
         200
         (prop/for-all [coll gen-numbers]
                       (let [n (count coll)
                             average (/ (sum coll) (double n))
                             {:keys [mean std-dev ci ci-half-width]
                              :as aggregate}
                             (opt-sample/aggregate coll)]
                         (and (= n (:n aggregate))
                              (close? average mean)
                              (= (opt-sample/convergence coll)
                                 (mapv #(opt-sample/aggregate (take % coll)) (range 1 (inc n))))
                              (if (= 1 n)
                                (and (== 0 std-dev) (nil? ci))
                                (and (close? (opt-maths/square std-dev)
                                             (/ (sum (map #(opt-maths/square (- % average)) coll))
                                                (dec n)))
                                     (= ci [(- mean ci-half-width) (+ mean ci-half-width)])))))))

(defspec req-ech-012-proportion-as-the-aggregate-of-the-values-test
         200
         (prop/for-all
          [successes (gen/choose 0 50) failures (gen/choose 0 50) scale (gen/choose 1 10)]
          (let [n (+ successes failures)]
            (or (zero? n)
                (let [{:keys [mean ci]} (opt-sample/proportion successes n scale)
                      aggregate (opt-sample/aggregate (concat (repeat successes scale)
                                                              (repeat failures 0)))]
                  (and (close? mean (:mean aggregate))
                       (= (nil? ci) (nil? (:ci aggregate)) (= 1 n))
                       (every? true? (map close? ci (:ci aggregate)))))))))

;; ********************************************************************************
;; Portable mathematics
;; ********************************************************************************

(defspec req-mat-003-004-005-comparisons-test
         200
         (prop/for-all [coll
                        (gen/vector (gen/one-of [(gen/return nil) gen/small-integer]))
                        x
                        gen/small-integer
                        [low high]
                        gen-interval
                        e
                        gen/nat]
                       (let [numbers (filter some? coll)
                             clamped (opt-maths/clamp low high x)]
                         (and (= (when (seq numbers) (apply min numbers))
                                 (transduce identity opt-maths/min coll))
                              (= (when (seq numbers) (apply max numbers))
                                 (transduce identity opt-maths/max coll))
                              (<= low clamped high)
                              (or (= x clamped) (not (<= low x high)))
                              (= (<= (opt-maths/abs (- x low)) e) (opt-maths/approx= e x low))))))

(defspec req-mat-006-007-008-010-sums-test
         200
         (prop/for-all [coefficients
                        (gen/not-empty (gen/vector gen/small-integer 1 5))
                        x
                        (gen/choose -10 10)
                        [x1 x2]
                        gen-interval
                        weights
                        (gen/map gen/keyword gen/small-integer {:max-elements 5})
                        crits
                        (gen/map gen/keyword gen/small-integer {:max-elements 5})]
                       (let [[a b] coefficients
                             b (or b 0)
                             crits (merge crits (zipmap (take 3 (keys weights)) (range)))]
                         (and (== (opt-maths/polynomial-value x coefficients)
                                  (sum (map-indexed (fn [i c] (* c (reduce * 1 (repeat i x))))
                                                    (reverse coefficients))))
                              (= (when (and (<= x1 x) (< x x2)) (+ (* a x) b))
                                 (opt-maths/interval-affine-fn a b x1 x2 x))
                              (close? (opt-maths/proportion even? coefficients)
                                      (/ (count (filter even? coefficients))
                                         (double (count coefficients))))
                              (= (opt-weighted-sum/weighted-sum weights crits)
                                 (sum (map (fn [[k w]] (* w (get crits k 0))) weights)))))))

(defspec req-mat-009-gamma-and-beta-test
         200
         (prop/for-all
          [a (gen-double 0.5 20.0) b (gen-double 0.5 20.0) p (gen-double 0.01 0.99)]
          (and (close? 1.0 (/ (opt-gamma/gamma (inc a)) (* a (opt-gamma/gamma a))))
               (close? (opt-gamma/log-gamma a) (opt-maths/log (opt-gamma/gamma a)))
               (close? (opt-gamma/log-beta a b)
                       (- (+ (opt-gamma/log-gamma a) (opt-gamma/log-gamma b))
                          (opt-gamma/log-gamma (+ a b))))
               (close? 1.0 (+ (opt-gamma/ibeta p a b) (opt-gamma/ibeta (- 1 p) b a)))
               (< (opt-maths/abs (- p (opt-gamma/ibeta (opt-gamma/ibetainv p a b) a b))) 1e-6)
               (< (opt-maths/abs
                   (- p (opt-gamma/lower-regularized-gamma a (opt-gamma/gamma-pinv p a))))
                  1e-6))))

(defspec req-mat-009-012-erfc-round-trip-test
         200
         (prop/for-all [x (gen-double -26.0 26.0) exponent (gen-double -300.0 -0.001)]
                       (let [p (opt-maths/pow 10.0 exponent)]
                         (and (close? 1.0 (+ (opt-gamma/erf x) (opt-gamma/erfc x)))
                              (close? 1.0 (/ (opt-gamma/erfc (opt-gamma/erfcinv p)) p))))))

;; ********************************************************************************
;; Comparison of criteria
;; ********************************************************************************

(def ^:private opposite
  {:better :worse
   :worse :better
   :equal :equal
   :nc :nc})

(def gen-crit
  "A criterion with some components among `:a`, `:b` and `:c`."
  (gen/map (gen/elements [:a :b :c]) (gen/choose 0 3)))

(def gen-comparator
  "The parameters of a comparator of criteria with components."
  (let [names (gen/not-empty (gen/vector-distinct (gen/elements [:a :b :c]) {:max-elements 3}))]
    (gen/one-of [(gen/fmap (fn [names]
                             #::opti{:crit-comp-name :strict
                                     :crit-names names})
                           names)
                 (gen/fmap (fn [weights]
                             #::opti{:crit-comp-name :weighted-sum
                                     :weights weights})
                           (gen/map (gen/elements [:a :b :c]) (gen/choose 0 3)))])))

(defspec req-cri-002-swapping-criteria-swaps-the-answer-test
         300
         (prop/for-all [params gen-comparator crit1 gen-crit crit2 gen-crit]
                       (let [f (opt-crit-comp/crit-comp-fn params)
                             answer (f crit1 crit2)]
                         (and (contains? opposite answer) (= (opposite answer) (f crit2 crit1))))))

(defspec req-cri-003-004-005-smaller-and-bigger-are-opposite-test
         200
         (prop/for-all
          [crit1
           (gen/one-of [(gen/return nil) gen/small-integer])
           crit2
           (gen/one-of [(gen/return nil) gen/small-integer])]
          (let [smaller ((opt-crit-comp/crit-comp-fn {::opti/crit-comp-name :smaller}) crit1 crit2)
                bigger ((opt-crit-comp/crit-comp-fn {::opti/crit-comp-name :bigger}) crit1 crit2)]
            (and (= (opposite smaller) bigger)
                 (= smaller
                    (cond
                      (or (nil? crit1) (nil? crit2)) :nc
                      (< crit1 crit2) :better
                      (> crit1 crit2) :worse
                      :else :equal))))))

(defspec req-cri-006-hierarchise-answers-as-its-first-unequal-component-test
         300
         (prop/for-all [order
                        (gen/vector (gen/hash-map ::opti/crit-name (gen/elements [:a :b :c])
                                                  ::opti/crit-comp-name (gen/elements [:smaller
                                                                                       :bigger]))
                                    1
                                    4)
                        crit1
                        gen-crit
                        crit2
                        gen-crit]
                       (= (or (->> order
                                   (map (fn [{::opti/keys [crit-name]
                                              :as params}]
                                          ((opt-crit-comp/crit-comp-fn params)
                                           (get crit1 crit-name)
                                           (get crit2 crit-name))))
                                   (remove #{:equal})
                                   first)
                              :equal)
                          ((opt-crit-comp/crit-comp-fn #::opti{:crit-comp-name :hierarchise
                                                               :order order})
                           crit1
                           crit2))))

(defspec req-cri-007-weighted-sum-test
         200
         (prop/for-all
          [weights
           (gen/map (gen/elements [:a :b :c]) (gen/one-of [(gen/return nil) (gen/choose 0 3)]))
           crit1
           gen-crit
           crit2
           gen-crit]
          (let [weighted (keep (fn [[k w]] (when (pos? (or w 0)) k)) weights)
                total (fn [crit] (sum (map (fn [k] (* (get weights k) (get crit k))) weighted)))]
            (= (if (every? #(and (contains? crit1 %) (contains? crit2 %)) weighted)
                 (get {-1 :better
                       0 :equal
                       1 :worse}
                      (compare (total crit1) (total crit2)))
                 :nc)
               ((opt-crit-comp/crit-comp-fn #::opti{:crit-comp-name :weighted-sum
                                                    :weights weights})
                crit1
                crit2)))))

(defspec req-cri-008-strict-test
         300
         (prop/for-all [names
                        (gen/vector-distinct (gen/elements [:a :b :c]) {:max-elements 3})
                        crit1
                        gen-crit
                        crit2
                        gen-crit]
                       (let [pairs (map (juxt crit1 crit2) names)]
                         (= (cond
                              (some #(some nil? %) pairs) :nc
                              (every? #(apply = %) pairs) :equal
                              (every? #(apply <= %) pairs) :better
                              (every? #(apply >= %) pairs) :worse
                              :else :nc)
                            ((opt-crit-comp/crit-comp-fn #::opti{:crit-comp-name :strict
                                                                 :crit-names names})
                             crit1
                             crit2)))))

(defspec req-cri-015-hierarchie-ordonnee-somme-ponderee-strict-nomme-test
         ;; Invariants hierarchieOrdonnee, sommePonderee and strictNomme
         100
         (prop/for-all [[crit-comp-name param]
                        (gen/elements [[:hierarchise ::opti/order]
                                       [:weighted-sum ::opti/weights]
                                       [:strict ::opti/crit-names]])
                        invalid
                        (gen/elements [nil 1 "a" :a])]
                       (every? #(= crit-comp-name
                                   (:crit-comp-name (opt-crit-comp/valid-crit-comp %)))
                               [{::opti/crit-comp-name crit-comp-name}
                                {::opti/crit-comp-name crit-comp-name
                                 param invalid}])))

;; ********************************************************************************
;; Evaluation of the criteria
;; ********************************************************************************

(defn- quantile-evaluation
  [share]
  #::opti{:crit-eval-name :quantile
          :quantile share})

(defspec req-cri-018-quantile-avec-part-test
         ;; Invariant quantileAvecPart
         100
         (prop/for-all
          [share
           (gen-double 0.0 1.0)
           invalid
           (gen/one-of
            [(gen-double 1.001 1e3) (gen-double -1e3 -0.001) (gen/elements [nil "0.5" :median])])]
          (and (fn? (opt-crit-eval/crit-eval-fn (quantile-evaluation share)))
               (every? #(and (nil? (opt-crit-eval/crit-eval-fn %))
                             (= [::opti/quantile]
                                (keys (get-in (opt-crit-eval/valid-crit-eval %) [:params :error]))))
                       [{::opti/crit-eval-name :quantile} (quantile-evaluation invalid)]))))

(defn- components-evaluation
  [components]
  #::opti{:crit-eval-name :components
          :components components})

(defspec req-cri-018-composantes-mesurees-test
         ;; Invariant composantesMesurees
         100
         (prop/for-all
          [components
           (gen/map gen/keyword
                    (gen/one-of [(gen/elements [#::opti{:crit-eval-name :mean}
                                                #::opti{:crit-eval-name :max}])
                                 (gen/fmap quantile-evaluation (gen-double 0.0 1.0))]))
           invalid
           (gen/elements [nil 1 "a" :a [:a]])]
          (and (fn? (opt-crit-eval/crit-eval-fn (components-evaluation components)))
               (every? #(and (nil? (opt-crit-eval/crit-eval-fn %))
                             (= [::opti/components]
                                (keys (get-in (opt-crit-eval/valid-crit-eval %) [:params :error]))))
                       [{::opti/crit-eval-name :components} (components-evaluation invalid)]))))

;; ********************************************************************************
;; Evaluation and representations
;; ********************************************************************************

(defspec req-eva-009-014-dart-test
         200
         (prop/for-all [seed gen/uuid radius (gen-double 0.1 100.0)]
                       (let [{::opt-montecarlo/keys [x y distance in?]
                              :as dart}
                             (opt-montecarlo/dart seed radius)]
                         (and (= dart (opt-montecarlo/dart seed radius))
                              (every? #(and (<= (- radius) %) (< % radius)) [x y])
                              (close? (* distance distance) (+ (* x x) (* y y)))
                              (= in? (< distance radius))))))

(defspec req-rep-001-002-representation-test
         200
         (prop/for-all
          [stock (gen/one-of [gen/uuid gen/string gen/small-integer (gen/return nil)])]
          (= (int? stock)
             (nil? (opt-rep/valid-rep {:stock [:map [:stock :int]]} :stock {:stock stock})))))

;; ********************************************************************************
;; Time based variables
;; ********************************************************************************

(def ^:private buckets (range 0 40))

(def gen-measures
  "Measures `[bucket value]`, several of them possibly in the same bucket."
  (gen/vector (gen/tuple (gen/choose 0 30) (gen/choose -10 10)) 0 20))

(def ^:private storages
  "For each kind of variable, its builder with each storage."
  {:additive [opt-tb-var/tb-var-additive-deltas opt-tb-var/tb-var-additive-contiguous]
   :latest [opt-tb-var/tb-var-latest-deltas
            opt-tb-var/tb-var-latest-contiguous
            opt-tb-var/tb-var-latest-appended]
   :cumulative [opt-tb-var/tb-var-cumulative-deltas
                opt-tb-var/tb-var-cumulative-contiguous
                opt-tb-var/tb-var-cumulative-appended]})

(defn- measured
  [tb-var measures]
  (reduce (fn [tb-var [bucket value]] (opt-tb-var/measure tb-var bucket value)) tb-var measures))

(defn- naive
  "The value of `bucket` after the `measures`, as the requirements state it."
  [kind default measures bucket]
  (case kind
    :additive (sum (cons default (keep (fn [[b v]] (when (= b bucket) v)) measures)))
    :cumulative (sum (cons default (keep (fn [[b v]] (when (<= b bucket) v)) measures)))
    :latest
    (get (into {} measures) (reduce max -1 (filter #(<= % bucket) (map first measures))) default)))

(defspec req-vtb-004-005-006-007-012-023-same-values-whatever-the-storage-test
         300
         (prop/for-all
          [kind (gen/elements (keys storages)) default gen/small-integer measures gen-measures]
          (let [expected (mapv #(naive kind default measures %) buckets)]
            (every? #(let [tb-var (measured (% default) measures)]
                       (and (= default (opt-tb-var/default tb-var))
                            (= expected (mapv (partial opt-tb-var/get-measure tb-var) buckets))))
                    (get storages kind)))))

(defspec req-vtb-002-a-measure-does-not-change-the-variable-test
         200
         (prop/for-all [build
                        (gen/elements (mapcat val storages))
                        measures
                        gen-measures
                        [bucket value]
                        (gen/tuple (gen/choose 0 30) (gen/choose -10 10))]
                       (let [tb-var (measured (build 0) measures)
                             values (vec (opt-tb-var/get-measures tb-var buckets))]
                         (opt-tb-var/measure tb-var bucket value)
                         (= values (vec (opt-tb-var/get-measures tb-var buckets))))))

(defspec req-vtb-008-order-of-the-measures-test
         200
         (prop/for-all [[build measures shuffled]
                        (gen/let [build (gen/elements (mapcat val storages))
                                  measures (gen/fmap #(vec (into {} %)) gen-measures)
                                  shuffled (gen/shuffle measures)]
                          [build measures shuffled])]
                       (= (vec (opt-tb-var/get-measures (measured (build 0) measures) buckets))
                          (vec (opt-tb-var/get-measures (measured (build 0) shuffled) buckets)))))

(defspec req-vtb-009-one-value-by-bucket-in-order-test
         200
         (prop/for-all [build
                        (gen/elements (mapcat val storages))
                        measures
                        gen-measures
                        asked
                        (gen/vector (gen/choose 0 40))]
                       (let [tb-var (measured (build 0) measures)]
                         (= (mapv (partial opt-tb-var/get-measure tb-var) asked)
                            (vec (opt-tb-var/get-measures tb-var asked))))))

(def gen-aggregates
  "Valid aggregates, in any order: gaps between some, the end left out for some, the last one endless or not."
  (gen/let [parts (gen/vector
                   (gen/tuple (gen/choose 0 3) (gen/choose 1 10) (gen/choose 1 4) gen/boolean)
                   1
                   4)]
    (->> parts
         (reduce (fn [[start aggregates] [gap width step end?]]
                   (let [start (+ start gap)
                         end (+ start width)]
                     [end
                      (conj aggregates
                            (cond-> #::opti{:start-bucket start
                                            :step step}
                              end? (assoc ::opti/end-bucket end)))]))
                 [0 []])
         second
         gen/shuffle)))

(defspec req-vtb-014-valid-aggregates-are-accepted-test
         200
         (prop/for-all [aggregates gen-aggregates]
                       (nil? (opt-tb-var/validate-aggregates aggregates))))

(defspec req-vtb-014-debut-positif-pas-strictement-positif-non-vide-test
         ;; Invariants debutPositif, pasStrictementPositif and nonVide, then two aggregates sharing a bucket
         200
         (prop/for-all [aggregates gen-aggregates start gen/nat width gen/nat]
                       (every? #(some? (opt-tb-var/validate-aggregates %))
                               [(conj aggregates {::opti/start-bucket (- -1 start)})
                                [{::opti/start-bucket start
                                  ::opti/step (- width)}]
                                [{::opti/start-bucket (+ start width)
                                  ::opti/end-bucket start}]
                                [{::opti/start-bucket start
                                  ::opti/end-bucket (+ start width 2)}
                                 {::opti/start-bucket (+ start width 1)}]])))

(defspec req-vtb-024-agregee-avec-agregateur-test
         ;; Invariant agregeeAvecAgregateur
         10
         (prop/for-all [start gen/nat build (gen/elements (mapcat val storages))]
                       (-> [{::opti/start-bucket start
                             ::opti/end-bucket start}]
                           opt-tb-var/aggregator
                           (opt-tb-var/tb-var-aggregated (build 0))
                           nil?)))

(defspec req-vtb-015-016-017-018-bucket-aggregate-round-trip-test
         300
         (prop/for-all
          [aggregates gen-aggregates]
          (let [aggregator (opt-tb-var/aggregator aggregates)
                to-aggregate (partial opt-tb-var/to-bucket-aggregate aggregator)
                translated (keep to-aggregate buckets)
                bucket-aggregates (distinct translated)]
            (and
             ;; Numbered one after the other, from 0
             (= bucket-aggregates (range (count bucket-aggregates)))
             (= bucket-aggregates (opt-tb-var/to-bucket-aggregates aggregator buckets))
             ;; The range of a bucket-aggregate is exactly its buckets
             (every? (fn [bucket-aggregate]
                       (let [[start end] (opt-tb-var/to-bucket aggregator bucket-aggregate)]
                         (and (< start end)
                              (every? #(= bucket-aggregate (to-aggregate %)) (range start end))
                              (not= bucket-aggregate (to-aggregate end))
                              (or (zero? start)
                                  (not= bucket-aggregate (to-aggregate (dec start)))))))
                     bucket-aggregates)))))

(defspec
 req-vtb-019-020-021-022-aggregated-variable-test
 200
 (prop/for-all
  [aggregates gen-aggregates build (gen/elements (mapcat val storages)) measures gen-measures]
  (let [aggregator (opt-tb-var/aggregator aggregates)
        to-aggregate (partial opt-tb-var/to-bucket-aggregate aggregator)
        tb-var (measured (opt-tb-var/tb-var-aggregated aggregator (build 0)) measures)
        inner (measured (build 0)
                        (keep (fn [[bucket value]] (when-let [b (to-aggregate bucket)] [b value]))
                              measures))]
    (and (= 0 (opt-tb-var/default tb-var))
         (= (mapv #(some->> (to-aggregate %)
                            (opt-tb-var/get-measure inner))
                  buckets)
            (mapv (partial opt-tb-var/get-measure tb-var) buckets))
         (= (vec (opt-tb-var/get-measures inner
                                          (opt-tb-var/to-bucket-aggregates aggregator buckets)))
            (vec (opt-tb-var/get-measures tb-var buckets)))))))
