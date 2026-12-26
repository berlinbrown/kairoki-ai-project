package kairoki

import java.io.{DataInputStream,DataOutputStream}

/** Fixed column count, variable sparse connections. Only used by snapshot v2. */
private object CorticalCodec:
  def write(out: DataOutputStream, c: Cortex): Unit =
    def path(p: PathEstimate): Unit =
      out.writeDouble(p.right)
      out.writeDouble(p.ahead)
      out.writeDouble(p.bearing)
      out.writeDouble(p.gaze)
    def cells(ids: Vector[Int]): Unit =
      out.writeByte(ids.size)
      ids.foreach(out.writeShort)
    path(c.path)
    out.writeLong(c.frames)
    cells(c.active)
    cells(c.forecast)
    out.writeByte(c.votes.size)
    c.votes.foreach(out.writeLong)
    val s = c.scores
    List(s.targets,s.predicted,s.hits,s.copies,s.matchedCopies).foreach(out.writeLong)
    out.writeByte(c.pending.fold(-1)(_.ordinal))
    out.writeBoolean(c.mixed)
    out.writeByte(c.traces.size)
    c.traces.foreach { trace =>
      out.writeLong(trace.id)
      path(trace.origin)
      cells(trace.pattern)
      out.writeByte(trace.projections.size)
      trace.projections.foreach { p =>
        out.writeByte(p.motor.ordinal)
        out.writeInt(p.trials)
        p.branches.foreach { b =>
          out.writeByte(b.synapses.size)
          b.synapses.foreach { syn =>
            out.writeShort(syn.axon)
            out.writeShort(syn.cell)
            out.writeByte(syn.permanence)
          }
        }
      }
    }

  def read(in: DataInputStream): Cortex =
    def byte = in.readUnsignedByte()
    def long = in.readLong()
    def path = PathEstimate(in.readDouble(),in.readDouble(),in.readDouble(),in.readDouble())
    def cells = Vector.fill(byte)(in.readUnsignedShort())
    val position = path
    val frames = long
    val active = cells
    val forecast = cells
    val votes = Vector.fill(byte)(long)
    val scores = Scores(long,long,long,long,long)
    val command = in.readByte().toInt
    val mixed = in.readBoolean()
    val traces = Vector.fill(byte) {
      val id = long
      val origin = path
      val pattern = cells
      val projections = Vector.fill(byte) {
        val motor = Motor.fromOrdinal(byte)
        val trials = in.readInt()
        val branches = Vector.fill(Retina.columns) {
          Branch(Vector.fill(byte)(Synapse(in.readUnsignedShort(),in.readUnsignedShort(),byte)))
        }
        Projection(motor,trials,branches)
      }
      Trace(id,origin,pattern,projections)
    }
    Cortex(position,traces,frames,active,forecast,votes,scores,
      Option.when(command>=0)(Motor.fromOrdinal(command)),mixed)
