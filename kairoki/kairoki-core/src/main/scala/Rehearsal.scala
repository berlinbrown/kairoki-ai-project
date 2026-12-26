package kairoki

/** Codes are computed exclusively from cortical firing and internal observations.
  * Repeated sensations can share a state even after the organism changes location.
  */
case class Context(code: Int)

object Context:
  def sense(cortex: Cortex, input: Percept): Context =
    val v = input.internal
    val flags = Vector(input.touch.contact, v.fullness > 0, v.pain > 0,
      v.energy < 40, v.hydration < 40, v.fatigue > 60, v.hunger > 60, v.health <= 0)
    val bits = flags.foldLeft(0)((n,flag) => n*2 + (if flag then 1 else 0))
    // One feature below the horizon per column. Reserve zero for absent vision.
    val visual = cortex.active.grouped(Retina.tiles).foldLeft(0) { (n,strip) =>
      n*33 + 1 + strip(2)%Retina.cells
    }
    Context(visual*256 + bits)

  /** A fixed preference for reductions in physiological deficits. No action labels enter here. */
  def burden(v: Vitals): Double =
    val needs = Vector(100-v.energy,v.hunger,100-v.hydration,v.fatigue,v.pain,100-v.health)
    needs.map(x => x*x).sum / 100

case class Transition(from: Context, motor: Motor, to: Context, count: Long, relief: Double)
case class Alternative(motor: Motor, samples: Long, immediate: Double, value: Double,
    likely: Context, probability: Double, route: Vector[Motor])

/** Finite-horizon internal simulations over a bounded empirical transition graph.
  * Search scratch space belongs to one query. Only observed transitions change memory.
  */
case class Rehearsal(edges: Vector[Transition] = Vector.empty, tested: Long = 0,
    error: Double = 0, noChangeError: Double = 0):
  def observe(from: Context, to: Context, e: Experience): Rehearsal =
    val action = e.decision.action
    val actual = Context.burden(e.decision.before.internal) - Context.burden(e.after.internal)
    val prior = edges.filter(t => t.from==from && t.motor==action)
    val samples = prior.map(_.count).sum
    val expected = prior.map(t => t.count*t.relief).sum / samples.max(1)
    val old = prior.find(_.to==to).getOrElse(Transition(from,action,to,0,0))
    val updated = old.copy(count=old.count+1,relief=old.relief+(actual-old.relief)/(old.count+1))
    val next = (edges.filterNot(_ == old) :+ updated).takeRight(Rehearsal.limit)
    if samples==0 then copy(edges=next)
    else Rehearsal(next,tested+1,error+math.abs(actual-expected),noChangeError+math.abs(actual))

  def simulate(start: Context, horizon: Int = Rehearsal.horizon): Vector[Alternative] =
    require(horizon>=1 && horizon<=Rehearsal.maxHorizon)
    val outgoing = edges.groupBy(_.from)
    val memo = scala.collection.mutable.Map.empty[(Context,Int),Vector[Alternative]]
    def search(at: Context, depth: Int): Vector[Alternative] =
      if depth==0 then Vector.empty
      else memo.getOrElseUpdate((at,depth), {
        val grouped = outgoing.getOrElse(at,Vector.empty).groupBy(_.motor)
        Motor.values.toVector.flatMap { action =>
          grouped.get(action).map { outcomes =>
            val total = outcomes.map(_.count).sum
            val immediate = outcomes.map(t => t.relief*t.count).sum/total
            def successor(t: Transition) = search(t.to,depth-1).headOption
            val future = outcomes.map(t => t.count * successor(t).fold(0.0)(_.value)).sum/total
            val likely = outcomes.maxBy(_.count)
            val path = action +: successor(likely).fold(Vector.empty[Motor])(_.route)
            Alternative(action,total,immediate,immediate+Rehearsal.discount*future,
              likely.to,likely.count.toDouble/total,path)
          }
        }.sortBy(a => (-a.value,a.motor.ordinal))
      })
    search(start,horizon)

object Rehearsal:
  val limit = 512
  val horizon = 4
  val maxHorizon = 8
  val discount = .9

/** Explore every untried motor and periodically probe alternatives after learning. */
object Planner extends Policy:
  def select(state: Memory, input: Percept): (Motor,Long,Int) =
    val choices = state.model.simulate(Context.sense(state.cortex,input))
    val next = state.rng * 6364136223846793005L + 1442695040888963407L
    val actions = Motor.values.toVector
    val unknown = actions.filterNot(a => choices.exists(_.motor==a))
    val probes = if unknown.nonEmpty then unknown else actions
    val motor = if unknown.nonEmpty || ((next >>> 24) & 7)==0 then
      probes(((next >>> 32)%probes.size).toInt)
    else choices.head.motor
    (motor,next,0)
