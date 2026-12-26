package kairoki

import java.io.*

/** Version 1 stores generated geometry by seed, plus mutable items and the latest RGB sample. */
object Codec:
  private def encode(write: DataOutputStream => Unit): Array[Byte] =
    val buffer = new ByteArrayOutputStream()
    val out = new DataOutputStream(buffer)
    out.writeInt(1)
    write(out)
    out.flush()
    buffer.toByteArray

  private def writeExperience(o: DataOutputStream, e: Experience): Unit =
    def percept(p: Percept): Unit =
      o.writeLong(p.tick)
      p.internal.values.foreach(o.writeDouble)
      o.writeBoolean(p.touch.contact)
      val m = p.motion
      List(m.distance,m.turn,m.headTurn).foreach(o.writeDouble)
      o.writeInt(p.brightness.getOrElse(-1))
    percept(e.decision.before)
    o.writeUTF(e.decision.action.toString)
    o.writeBoolean(e.decision.manual)
    percept(e.after)

  def event(e: Experience) = encode(writeExperience(_,e))

  def save(sim: Simulation) = encode { o =>
    val r = sim.state
    val m = r.memory
    o.writeLong(r.seed)
    o.writeInt(r.hz)
    o.writeUTF(m.id)
    o.writeLong(m.age)
    o.writeLong(m.processed)
    o.writeLong(m.rng)
    o.writeUTF(m.held.toString)
    o.writeInt(m.remaining)
    o.writeInt(m.recent.size)
    m.recent.foreach(writeExperience(o,_))
    r.body.vitals.values.foreach(o.writeDouble)
    o.writeDouble(r.body.spent)
    o.writeInt(r.body.gut.size)
    r.body.gut.foreach { b =>
      val f = b.meal
      List(f.amount,f.fuel,f.water,f.toxin,b.elapsed).foreach(o.writeDouble)
    }
    val p = r.scene.pose
    List(p.x,p.z,p.yaw,p.head,r.distance).foreach(o.writeDouble)
    val changed = r.scene.items.filter(_.ready > 0)
    o.writeInt(changed.size)
    changed.foreach { i =>
      o.writeInt(i.id)
      o.writeLong(i.ready)
    }
    o.writeInt(r.encountered.size)
    r.encountered.toVector.sorted.foreach(o.writeInt)
    o.writeLong(r.consumed)
    o.writeInt(r.meals.size)
    r.meals.foreach { case (tick,k) =>
      o.writeLong(tick)
      o.writeUTF(k.toString)
    }
    o.write(sim.eye)
  }

  def load(bytes: Array[Byte]): Simulation =
    val in = new DataInputStream(new ByteArrayInputStream(bytes))
    require(in.readInt() == 1, "Unsupported checkpoint")
    def d = in.readDouble()
    def n = in.readInt()
    def l = in.readLong()
    def vitals = Vitals(d,d,d,d,d,d,d)
    def percept = Percept(l,vitals,Touch(in.readBoolean()),Motion(d,d,d),Option(n).filter(_ >= 0))
    def experience =
      val before = percept
      val decision = Decision(before.tick+1,before,Motor.valueOf(in.readUTF()),in.readBoolean())
      Experience(decision,percept)
    val seed = l
    val hz = n
    val memory = Memory(in.readUTF(),l,l,l,Motor.valueOf(in.readUTF()),n,Vector.fill(n)(experience))
    val v = vitals
    val spent = d
    val body = Body(v,Vector.fill(n)(Bolus(Meal(d,d,d,d),d)),spent)
    val pose = Pose(d,d,d,d)
    val distance = d
    var items = Scene.generate(seed).items
    val count = n
    for _ <- 0 until count do
      val id = n
      items = items.updated(id,items(id).copy(ready=l))
    val run = Run(seed,hz,memory,body,Scene(pose,items),distance,Vector.fill(n)(n).toSet,
      l,Vector.fill(n)((l,Kind.valueOf(in.readUTF()))))
    new Simulation(run,Some(Vision(in.readNBytes(12288))))
