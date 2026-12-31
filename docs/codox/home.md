# auto-opti guides

This library is a collection of features that can be used independently one from each other, except for some cases where it is explicitly stated.

## Randomness

### [Pseudo random number generator](prng.html)

Generate random numbers shaped for optimization.

### [Probability distribution](proba_dist.html)

Leverage PRNG to create probabilistic distribution.

### [Sample of data](sample.html)

Calculate statistics on a sample

## Optimization transformation

### [Criteria comparison](crit_comp.html)

Compare two criteria to have informations on underneath solution performance.

### [Criteria evaluation](crit_eval.html)

Summarize the solutions of several replications into one criterion

### [Evaluation](eval.html)

Evaluate a representation to obtain a solution

### Transformation - TODO

Hold, validate and execute the chain: representation -> evaluation -> solution -> criteria evaluation -> criteria -> criteria comparison

## Time

### [Time based variable](tb_var.html)

Store data over time, with different storing strategy, and different semantics.

### Time management -  TODO

- Interface for time in optimization
- Implementation as Clojure date - [See javatime](https://github.com/dm3/clojure.java-time)
- Implementation as integer, one date is a bucket number
- Implementation as variable bucket management [different bucket size]

## Scenario - TODO

- Scenario portfolio
- Scenario persistence

### [Execution](execution.html)

Launch tasks, one at a time or several at once, with an executor.

### Optimization runner

- Randomized setup - when some parameters of the optimization are random variable
- Replications: the same model evaluated with several seeds
