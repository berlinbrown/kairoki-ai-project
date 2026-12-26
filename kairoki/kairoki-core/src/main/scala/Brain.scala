package kairoki

enum Motor:
  case Forward, Left, Right, LookLeft, LookRight, Eat, Rest

trait Signal
final case class Vision(rgb: Array[Byte]) extends Signal:
  require(rgb.length == 64 * 64 * 3)
final case class Touch(contact: Boolean) extends Signal
final case class Motion(distance: Double, turn: Double, headTurn: Double) extends Signal
final case class Vitals(energy: Double = 80, hunger: Double = 20, hydration: Double = 95,
    fullness: Double = 0, fatigue: Double = 0, pain: Double = 0, health: Double = 100) extends Signal:
  def values = Vector(energy, hunger, hydration, fullness, fatigue, pain, health)

case class Observation(tick: Long, internal: Vitals, touch: Touch, motion: Motion,
    vision: Option[Vision], extra: List[Signal] = Nil)
case class Percept(tick: Long, internal: Vitals, touch: Touch, motion: Motion, brightness: Option[Int])
case class Decision(sequence: Long, before: Percept, action: Motor, manual: Boolean)
case class Experience(decision: Decision, after: Percept)
enum Control:
  case Random, Curiosity, Plan

case class Memory(id: String, age: Long, processed: Long, rng: Long, held: Motor,
    remaining: Int, recent: Vector[Experience] = Vector.empty, cortex: Cortex = Cortex(),
    control: Control = Control.Random, model: Rehearsal = Rehearsal()):
  def curiosity = control == Control.Curiosity
  def context = recent.lastOption.map(e => Context.sense(cortex,e.after))
  def rehearse(depth: Int = Rehearsal.horizon): Vector[Alternative] =
    context.toVector.flatMap(model.simulate(_,depth))

trait Controller:
  def decide(input: Observation, manual: Option[Motor]): Decision
  def complete(outcome: Observation): Experience
  def snapshot: Memory

trait Policy:
  def select(state: Memory, input: Percept): (Motor, Long, Int)

object Explore extends Policy:
  def select(state: Memory, input: Percept) =
    if state.remaining > 0 then (state.held, state.rng, state.remaining - 1)
    else
      val next = state.rng * 6364136223846793005L + 1442695040888963407L
      val action = ((next >>> 32) % 12).toInt match
        case n if n < 5 => Motor.Forward
        case 5 => Motor.Left
        case 6 => Motor.Right
        case 7 => Motor.LookLeft
        case 8 => Motor.LookRight
        case 9 | 10 => Motor.Eat
        case _ => Motor.Rest
      (action, next, if action == Motor.Eat then 0 else 4 + ((next >>> 24) % 13).toInt)

class Brain(initial: Memory, policy: Policy = Explore, capacity: Int = 32,
    cognition: Cognition = Baseline) extends Controller:
  require(capacity > 0)
  private var state = initial
  private val pending = scala.collection.mutable.Queue.empty[Decision]
  def snapshot =
    require(pending.isEmpty)
    state

  def setCuriosity(enabled: Boolean): Unit =
    setControl(if enabled then Control.Curiosity else Control.Random)

  def setControl(control: Control): Unit =
    require(pending.isEmpty)
    state = state.copy(control=control,remaining=0)

  protected def process(o: Observation): Percept =
    val light = o.vision.map(v => v.rgb.iterator.map(_ & 255).sum / v.rgb.length)
    Percept(o.tick, o.internal, o.touch, o.motion, light)

  def decide(input: Observation, manual: Option[Motor]) =
    require(input.tick == state.age && pending.isEmpty)
    val observation = process(input)
    if state.cortex.frames == 0 then
      input.vision.foreach(v => state = state.copy(cortex=state.cortex.observe(v)))
    val controller = state.control match
      case Control.Random => policy
      case Control.Curiosity => Curiosity
      case Control.Plan => Planner
    val (motor, rng, remaining) = manual.fold(controller.select(state, observation))(a => (a, state.rng, 0))
    state = state.copy(rng = rng, held = motor, remaining = remaining)
    val d = Decision(input.tick + 1, observation, motor, manual.isDefined)
    pending.enqueue(d)
    d

  def complete(outcome: Observation) =
    require(pending.headOption.exists(_.sequence == outcome.tick))
    val e = Experience(pending.dequeue(), process(outcome))
    val next = state.cortex.advance(e.decision.action,outcome.motion,outcome.vision)
    val from = Context.sense(state.cortex,e.decision.before)
    val to = Context.sense(next,e.after)
    state = state.copy(age = outcome.tick,
      processed = state.processed + 3 + outcome.vision.size + outcome.extra.size,
      recent = cognition.learn(state,e,capacity),
      cortex = next, model = state.model.observe(from,to,e))
    e

/** Descriptive estimates only. Exploration never consults these measurements. */
case class Activity(focus: String, drive: Double, predictedEnergyChange: Option[Double])

trait Cognition:
  def activity(memory: Memory): Option[Activity] =
    memory.recent.lastOption.map { e =>
      Activity(attention(e.after), motivation(e.after.internal), predict(associate(memory,memory.held)))
    }
  def attention(p: Percept): String
  def motivation(v: Vitals): Double
  def associate(memory: Memory, action: Motor): Vector[Experience]
  def predict(samples: Vector[Experience]): Option[Double]
  def learn(memory: Memory, e: Experience, capacity: Int): Vector[Experience]

object Baseline extends Cognition:
  def attention(p: Percept) =
    if p.touch.contact then "touch"
    else if p.brightness.isDefined then "vision"
    else if p.motion.distance > 0 then "motion"
    else "internal"
  def motivation(v: Vitals) = List(v.hunger,v.fatigue,v.pain,100-v.hydration,100-v.energy).max
  def associate(memory: Memory, action: Motor) = memory.recent.filter(_.decision.action == action)
  def predict(samples: Vector[Experience]) =
    Option.when(samples.nonEmpty)(samples.map(e => e.after.internal.energy-e.decision.before.internal.energy).sum/samples.size)
  def learn(memory: Memory, e: Experience, capacity: Int) = (memory.recent :+ e).takeRight(capacity)
