(ns auto-opti.proba-dist.distribution-protocol
  "Probabilistic distributions protocol."
  {:no-doc true})

(defprotocol Distribution
  (draw [this]
   "Returns a random value following that distribution.")
  (median [this]
   "Returns the median of the distribution.")
  (cumulative [this p]
   "Returns the probability to draw a value less than or equal to `p`.")
  (minimum [this]
   "Minimum.")
  (maximum [this]
   "Maximum.")
  (quantile [this x]
   "Returns the smallest value whose cumulative probability reaches `x`."))

(defn first-reaching
  "The smallest integer whose probability by the function `cumulative` reaches `p`: `k`, computed by a formula, or its
  neighbour when the rounding of that formula missed it."
  [cumulative p k]
  (let [k (long k)]
    (cond
      (< (cumulative k) p) (inc k)
      (>= (cumulative (dec k)) p) (dec k)
      :else k)))

(defn iqr
  "Returns the interquartile range of that `distribution`, `nil` when its quantiles are not numbers."
  [distribution]
  (let [q1 (quantile distribution 0.25)
        q3 (quantile distribution 0.75)]
    (when (and (number? q1) (number? q3)) (- q3 q1))))

(defn summary
  "Returns the 5-number distribution summary and the interquartile range."
  [distribution]
  (let [q1 (quantile distribution 0.25)
        q3 (quantile distribution 0.75)]
    {:min (minimum distribution)
     :q1 q1
     :median (quantile distribution 0.5)
     :q3 q3
     :max (maximum distribution)
     :iqr (when (and (number? q1) (number? q3)) (- q3 q1))}))

(defn critical-probability
  "The probability whose quantile is the critical value at risk `alpha`: `1 - alpha/2` for a two-tailed test (`:<>`),
  `alpha` for a left-tailed one (`:<`), `1 - alpha` for a right-tailed one (`:>`)."
  [alpha tails]
  (case tails
    :<> (- 1 (* 0.5 alpha))
    :< alpha
    :> (- 1 alpha)))

(defn critical-value
  ([distribution] (critical-value distribution 0.05))
  ([distribution alpha] (critical-value distribution alpha :<>))
  ([distribution alpha tails] (quantile distribution (critical-probability alpha tails))))
