package kairoki

/** A controlled sequence of interoceptive observations. Each demonstration
  * resets the input, preserving the same learner across trials.
  */
object InternalTrial:
  case class Result(route: Motor, immediate: Motor, planned: Motor, twoStepValue: Double)

  def run(route: Motor, recovery: Boolean = true): Result =
    val brain = new Brain(Memory("internal",0,0,17,Motor.Rest,0))
    val start = Vitals(energy=41,hunger=61)
    val small = start.copy(hunger=59)
    val cost = start.copy(energy=39)
    val end = small.copy(energy=if recovery then 65 else 40)
    def sample(tick: Long, v: Vitals) = Observation(tick,v,Touch(false),Motion(0,0,0),None)
    def show(before: Vitals, action: Motor, after: Vitals): Unit =
      val d = brain.decide(sample(brain.snapshot.age,before),Some(action))
      brain.complete(sample(d.sequence,after))

    // Expose all first actions and exactly one continuation from the costly state.
    for motor <- Motor.values do show(start,motor,if motor==route then cost else small)
    show(cost,Motor.values((route.ordinal+1)%Motor.values.length),end)
    val memory = brain.snapshot
    val root = Context.sense(memory.cortex,memory.recent.head.decision.before)
    val one = memory.model.simulate(root,1)
    val two = memory.model.simulate(root,2)
    Result(route,one.head.motor,two.head.motor,two.find(_.motor==route).get.value)

  def csv: String =
    val rows = for
      recovery <- Vector(true,false)
      action <- Motor.values.toVector
      result = run(action,recovery)
    yield s"$recovery,$action,${result.immediate},${result.planned},${result.twoStepValue}"
    ("recovery,costlyAction,oneStepChoice,twoStepChoice,costlyActionValue" +: rows).mkString("","\n","\n")
