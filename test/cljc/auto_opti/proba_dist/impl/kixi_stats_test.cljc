(ns auto-opti.proba-dist.impl.kixi-stats-test
  (:require
   [auto-opti                                  :as-alias opti]
   [auto-opti.prng.impl.xoroshiro128           :as opt-prng-xoro]
   [auto-opti.proba-dist                       :as opt-dstb]
   [auto-opti.proba-dist.distribution-protocol :as opt-distribution-prot]
   [auto-opti.proba-dist.impl.kixi-stats       :as sut]
   #?@(:clj [[clojure.test :refer [deftest is testing]]]
       :cljs [[cljs.test :refer [deftest is testing] :include-macros true]])))

(def seed #uuid "9fa7b74d-2414-4815-9cfd-a7b9af715b6a")

(defn prng [] (opt-prng-xoro/make seed))

(deftest Kixi-test
  (is (boolean? (-> (sut/make-bernoulli (prng) 0.5)
                    opt-distribution-prot/draw))
      "Is bernoulli working?")
  (is (float? (-> (sut/make-beta (prng) 0.5 0.7)
                  opt-distribution-prot/draw))
      "Is beta working?")
  (is (integer? (-> (sut/make-beta-binomial (prng) 2 0.5 0.7)
                    opt-distribution-prot/draw))
      "Is beta-binomial working?")
  (is (integer? (-> (sut/make-binomial (prng) 5 0.7)
                    opt-distribution-prot/draw))
      "Is binomial working?")
  (is (float? (-> (sut/make-cauchy (prng) 0.4 0.6)
                  opt-distribution-prot/draw))
      "Is cauchy working?")
  (is (float? (-> (sut/make-chi-squared (prng) 3)
                  opt-distribution-prot/draw))
      "Is chi-squared working?")
  (is (every? float?
              (-> (sut/make-dirichlet (prng) [3 4.0])
                  opt-distribution-prot/draw))
      "Is dirichlet working?")
  (is (every? integer?
              (-> (sut/make-dirichlet-multinomial (prng) 3 [3 4.0])
                  opt-distribution-prot/draw))
      "Is dirichlet multinomial working?")
  (testing "Is f working?"
    (is (float? (-> (sut/make-f (prng) 0.4 0.7)
                    opt-distribution-prot/draw))))
  (testing "Is gamma rate working?"
    (is (float? (-> (sut/make-gamma-rate (prng) 0.4 0.7)
                    opt-distribution-prot/draw))))
  (testing "Is gamma scale working?"
    (is (float? (-> (sut/make-gamma-scale (prng) 0.4 0.7)
                    opt-distribution-prot/draw))))
  (testing "Is log normal working?"
    (is (float? (-> (sut/make-log-normal (prng) 0.4 0.7)
                    opt-distribution-prot/draw))))
  (testing "Is multinomial working?"
    (is (every? integer?
                (-> (sut/make-multinomial (prng) 12 [0.4 0.7])
                    opt-distribution-prot/draw))))
  (testing "Is pareto working?"
    (is (float? (-> (sut/make-pareto (prng) 0.4 0.7)
                    opt-distribution-prot/draw))))
  (testing "Is poisson working?"
    (is (integer? (-> (sut/make-poisson (prng) 0.4)
                      opt-distribution-prot/draw))))
  (testing "Is t working?"
    (is (float? (-> (sut/make-t (prng) 0.4)
                    opt-distribution-prot/draw))))
  (testing "Is weibull working?"
    (is (float? (-> (sut/make-weibull (prng) 0.4 1.4)
                    opt-distribution-prot/draw)))))


(def kixi-params
  "Parameters of each kixi distribution of the default registry."
  {:bernoulli #::opti{:p 0.3}
   :beta #::opti{:alpha 0.7
                 :beta 0.5}
   :beta-binomial #::opti{:n 2
                          :alpha 0.5
                          :beta 0.7}
   :binomial #::opti{:n 5
                     :p 0.7}
   :cauchy #::opti{:location 0.4
                   :scale 0.6}
   :chi-squared #::opti{:k 3}
   :dirichlet #::opti{:alphas [3 4.0]}
   :dirichlet-multinomial #::opti{:n 3
                                  :alphas [3 4.0]}
   :f #::opti{:d1 0.4
              :d2 0.7}
   :gamma #::opti{:shape 0.4
                  :scale 0.7}
   :log-normal #::opti{:location 0.4
                       :scale 0.7}
   :multinomial #::opti{:n 12
                        :probs [0.4 0.6]}
   :pareto #::opti{:scale 0.4
                   :shape 0.7}
   :poisson #::opti{:lambda 10}
   :t #::opti{:v 0.4}
   :weibull #::opti{:shape 1.4
                    :scale 0.4}})

(defn- draws
  [dstb-name]
  (-> (kixi-params dstb-name)
      (assoc ::opti/dstb-name dstb-name ::opti/seed seed)
      opt-dstb/distribution
      (opt-dstb/draws 5)))

(deftest reproducible-test
  (testing "Same seed, same draws, for each kixi distribution"
    (doseq [dstb-name (keys kixi-params)]
      (is (= (draws dstb-name) (draws dstb-name)) (str dstb-name))))
  (testing "Draws are the same in clj and cljs" (is (= [12 8 16 10 10] (draws :poisson)))))

(deftest weibull-test
  (testing "Weibull of shape 1 is exponential of mean `scale`"
    (let [n 2000
          mean (-> #::opti{:dstb-name :weibull
                           :shape 1
                           :scale 10
                           :seed seed}
                   opt-dstb/distribution
                   (opt-dstb/draws n)
                   (as-> d (/ (reduce + d) n)))]
      (is (< 9 mean 11)))))
