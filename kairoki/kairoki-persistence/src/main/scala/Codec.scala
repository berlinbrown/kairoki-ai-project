package kairoki

import java.io.*

/** v2 appends neural state, v3 adds learned transitions. Events stay v1. */
object Codec:
  private def encode(version: Int)(write: DataOutputStream => Unit): Array[Byte] =
    val buffer = new ByteArrayOutputStream()
    val out = new DataOutputStream(buffer)
    out.writeInt(version)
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

  def event(e: Experience) = encode(1)(writeExperience(_,e))

  def save(sim: Simulation) = encode(3) { o =>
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
    o.writeBoolean(m.curiosity)
    CorticalCodec.write(o,m.cortex)
    o.writeUTF(m.control.toString)
    o.writeLong(m.model.tested)
    o.writeDouble(m.model.error)
    o.writeDouble(m.model.noChangeError)
    o.writeInt(m.model.edges.size)
    m.model.edges.foreach { edge =>
      o.writeInt(edge.from.code)
      o.writeByte(edge.motor.ordinal)
      o.writeInt(edge.to.code)
      o.writeLong(edge.count)
      o.writeDouble(edge.relief)
    }
  }

  def load(bytes: Array[Byte]): Simulation =
    val in = new DataInputStream(new ByteArrayInputStream(bytes))
    val version = in.readInt()
    require(version >= 1 && version <= 3, "Unsupported checkpoint")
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
    val eye = Vision(in.readNBytes(12288))
    val neural = if version == 1 then memory else
      memory.copy(control=if in.readBoolean() then Control.Curiosity else Control.Random,
        cortex=CorticalCodec.read(in))
    val restored = if version < 3 then neural else
      val control = Control.valueOf(in.readUTF())
      val tested = l
      val error = d
      val baseline = d
      val size = n
      require(size>=0 && size<=Rehearsal.limit)
      val edges = Vector.fill(size) {
        Transition(Context(n),Motor.fromOrdinal(in.readUnsignedByte()),Context(n),l,d)
      }
      neural.copy(control=control,model=Rehearsal(edges,tested,error,baseline))
    new Simulation(run.copy(memory=restored),Some(eye))
