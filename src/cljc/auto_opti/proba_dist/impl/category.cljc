(ns auto-opti.proba-dist.impl.category
  "A category distribution."
  {:no-doc true}
  (:require
   [auto-opti.prng.stateful                    :as opt-prng-stateful]
   [auto-opti.proba-dist.distribution-protocol :as opt-prot]))

(defn pick-category
  [value categories]
  (loop [value value
         [[k v] & rcategories] categories]
    (cond
      (< value 0) nil
      (< value v) k
      (empty? rcategories) nil
      :else (recur (- value v) rcategories))))

(defn cumulated-weight
  "Returns the sum of the weights of the `categories` up to `category` included, or nil if `category` is not found."
  [category categories]
  (loop [acc 0
         categories (seq categories)]
    (when-let [[[k v] & rcategories] categories]
      (if (= k category) (+ acc v) (recur (+ acc v) rcategories)))))

(defrecord Category [prng categories total-weight]
  opt-prot/Distribution
    (draw [_]
      (when (pos? total-weight)
        (-> prng
            (opt-prng-stateful/rnd-double 0 total-weight)
            (pick-category categories))))
    (median [_]
      (-> (/ total-weight 2)
          (pick-category categories)))
    (cumulative [_ category]
      (when (pos? total-weight)
        (some-> (cumulated-weight category categories)
                (/ total-weight))))
    (minimum [_] (ffirst categories))
    (maximum [_] (first (last categories)))
    (quantile [_ p]
      (when (pos? total-weight)
        (if (>= p 1.0) (first (last categories)) (pick-category (* p total-weight) categories)))))

(defn valid-categories?
  "Whether the weight of each of the `categories` is a number `>= 0`."
  [categories]
  (every? #(and (number? %) (>= % 0)) (map second categories)))

(defn make
  "Generates a distribution drawing each category with a probability proportional to its weight, `ℝ >= 0`."
  [prng categories]
  (when (valid-categories? categories)
    (->Category prng categories (apply + (map second categories)))))
