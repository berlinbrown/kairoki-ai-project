package kairoki

import java.util.UUID

case class Run(seed: Long, hz: Int, memory: Memory, body: Body, scene: Scene,
    distance: Double = 0, encountered: Set[Int] = Set.empty, consumed: Long = 0,
    meals: Vector[(Long, Kind)] = Vector.empty):
  require(hz >= 10 && hz <= 200 && hz % 10 == 0)
  def tick = memory.age
  def seconds = tick.toDouble / hz

object Run:
  def fresh(seed: Long, hz: Int = 20) =
    Run(seed, hz, Memory(UUID.randomUUID.toString,0,0,seed,Motor.Rest,0),Body(),Scene.generate(seed))

/** Single-writer runtime. Only the owner may call step. */
class Simulation(initial: Run, restored: Option[Vision] = None):
  private val brain = new Brain(initial.memory)
  private var current = initial
  private val period = initial.hz / 10
  private var frame = restored.getOrElse(Camera.eye(initial.scene,initial.tick,initial.hz))
  def eye = frame.rgb.clone()
  def state = current

  def setCuriosity(enabled: Boolean): Unit =
    setControl(if enabled then Control.Curiosity else Control.Random)

  def setControl(control: Control): Unit =
    brain.setControl(control)
    current = current.copy(memory=brain.snapshot)

  def step(manual: Option[Motor] = None, sensor: Option[Vision] = None): Experience =
    val r = current
    require(r.body.alive)
    val last = r.memory.recent.lastOption.map(_.after)
    val before = Observation(r.tick,r.body.vitals,last.fold(Touch(false))(_.touch),
      last.fold(Motion(0,0,0))(_.motion),Option.when(r.tick % period == 0)(frame))
    val decision = brain.decide(before,manual)
    val t = decision.sequence
    val (scene,motion,contact,food,near) = r.scene.move(decision.action,t,r.hz,r.body.canEat)
    val meal = food.map(i => i.kind match
      case Kind.Berry => Meal(20,18,12,0)
      case Kind.Cap => Meal(20,1,1,0)
      case Kind.Bitter => Meal(20,2,1,50)
      case _ => throw new IllegalStateException("Non-edible intake"))
    val body = r.body.advance(1.0/r.hz, decision.action, meal)
    val sample = Option.when(t % period == 0)(sensor.getOrElse(Camera.eye(scene,t,r.hz)))
    sample.foreach(v => frame = v)
    val experience = brain.complete(Observation(t,body.vitals,Touch(contact),motion,sample))
    current = r.copy(memory=brain.snapshot,body=body,scene=scene,
      distance=r.distance+motion.distance,encountered=r.encountered ++ near,
      consumed=r.consumed+food.size,meals=(r.meals ++ food.map(i => (t,i.kind))).takeRight(12))
    experience
