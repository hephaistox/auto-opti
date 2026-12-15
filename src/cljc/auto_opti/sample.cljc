(ns auto-opti.sample
  "Functions manipulating set of numbers for probalistic analyzis.

  Some functions are inspired from `https://github.com/MastodonC/kixi.stats`.
  and optimization tips about `http://hugoduncan.org/criterium/0.4/uberdoc.html`."
  (:require
   [auto-opti.maths       :as opt-maths]
   [auto-opti.maths.gamma :as opt-maths-gamma]))

(defn average
  "Compute the average of the collection `coll`.

  Execution time mean : 86.310310 µs, std-dev 546.868164 ns."
  [coll]
  (let [n (count coll)] (when (pos? n) (/ (reduce + 0 coll) n))))

(defn variance
  "Variance of a collection `coll`.

  Execution time mean : 76.108405 µs, std-dev = 1.321352 ns"
  [coll]
  (let [[sum-of-squares sum-of n]
        (reduce (fn [[^double sum-of-squares ^double sum-of k] ^double elt]
                  [(+ sum-of-squares (opt-maths/square elt)) (+ sum-of elt) (inc k)])
                [0 0 0]
                coll)]
    (when-not (or (nil? n) (zero? n)) (- (/ sum-of-squares n) (opt-maths/square (/ sum-of n))))))

(defn standard-deviation
  "Returns the standard deviation of the collection `coll`."
  [coll]
  (when-let [v (variance coll)] (when (some? v) (opt-maths/sqrt v))))

(defn median
  "Returns the median of the collection `coll`."
  [coll]
  (let [sorted (sort coll)
        n (count sorted)
        i (bit-shift-right n 1)]
    (when (pos? n) (if (odd? n) (nth sorted i) (average [(nth sorted (dec i)) (nth sorted i)])))))

(defn midrange
  "Find the midrange of the collection `coll`."
  [coll]
  (when-not (empty? coll)
    (average [(reduce opt-maths/min-double coll) (reduce opt-maths/max-double coll)])))

(defn midrange-double
  "Find the midrange of the collection `coll`."
  [coll]
  (when-not (empty? coll)
    (average [(reduce opt-maths/min-double coll) (reduce opt-maths/max-double coll)])))

(defn midrange-long
  "Find the midrange of the collection `coll`."
  [coll]
  (when-not (empty? coll)
    (average [(reduce opt-maths/min-long coll) (reduce opt-maths/max-long coll)])))

(defn n "Returns the number of elements in the sample" [coll] (count coll))

(defn erf
  "Error function of `x`, the one of `auto-opti.maths.gamma/erf` (Chebyshev approximation, far below the `1.5e-7`
  maximum error of the Abramowitz and Stegun 7.1.26 polynomial it replaces)."
  [x]
  (opt-maths-gamma/erf x))

(defn freq
  "Compute frequencies of element based on their interval"
  [coll interval]
  (->> coll
       (map #(* interval (int (/ % interval))))
       frequencies))
