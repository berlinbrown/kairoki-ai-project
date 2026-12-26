package kairoki

import scala.math.*

enum Kind(val radius: Double):
  case Pine extends Kind(.34)
  case Shrub extends Kind(.55)
  case Stone extends Kind(.64)
  case Pond extends Kind(4)
  case Berry extends Kind(.16)
  case Cap extends Kind(.16)
  case Bitter extends Kind(.16)

case class Item(id: Int, kind: Kind, x: Double, z: Double, ready: Long = 0):
  def edible = kind.radius < .2
  def distance(a: Double, b: Double) = hypot(a - x, b - z)

case class Pose(x: Double = 0, z: Double = 0, yaw: Double = 0, head: Double = 0)
case class Scene(pose: Pose, items: Vector[Item]):
  def move(action: Motor, tick: Long, hz: Int, canEat: Boolean): (Scene, Motion, Boolean, Option[Item], Set[Int]) =
    val p = pose
    val turn = (if action == Motor.Left then -2.2 else if action == Motor.Right then 2.2 else 0) / hz
    val head = (p.head + (if action == Motor.LookLeft then -2.0 else if action == Motor.LookRight then 2.0 else 0) / hz).max(-1.4).min(1.4)
    val step = if action == Motor.Forward then 2.4 / hz else 0.0
    val x = p.x + sin(p.yaw) * step
    val z = p.z + cos(p.yaw) * step
    val blocked = abs(x) > 24.7 || abs(z) > 24.7 || items.exists(i => !i.edible && i.distance(x,z) < i.kind.radius + .3)
    val q = Pose(if blocked then p.x else x, if blocked then p.z else z, p.yaw + turn, head)
    val near = items.filter(i => i.ready <= tick && i.distance(q.x,q.z) <= i.kind.radius + .75)
    val eaten = Option.when(action == Motor.Eat && canEat)(near.filter(_.edible).minByOption(_.distance(q.x,q.z))).flatten
    val updated = eaten.fold(items)(i => items.updated(i.id, i.copy(ready = tick + 45L * hz)))
    (Scene(q, updated), Motion(if blocked then 0 else step, turn, head - p.head), blocked, eaten, near.map(_.id).toSet)

object Scene:
  def generate(seed: Long): Scene =
    val rand = new scala.util.Random(seed)
    import Kind.*
    var items = Vector(Item(0, Pond, -6, 6), Item(1, Berry, .35, .65))
    for n <- 0 until 450 do
      val kind = if n < 55 then Pine else if n < 95 then Shrub else if n < 125 then Stone
        else Vector(Berry, Cap, Bitter)(rand.nextInt(3))
      var placed = false
      while !placed do
        val x = rand.nextDouble() * 48 - 24
        val z = rand.nextDouble() * 48 - 24
        if hypot(x,z) > 1.6 && items.forall(i => i.distance(x,z) > kind.radius + i.kind.radius + .15) then
          items :+= Item(items.size, kind, x, z)
          placed = true
    Scene(Pose(), items)
