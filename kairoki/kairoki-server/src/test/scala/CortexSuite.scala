package kairoki

import java.nio.ByteBuffer

class CortexSuite extends munit.FunSuite:
  private val still = Motion(0,0,0)
  private def solid(channel: Int): Vision =
    Vision(Array.tabulate[Byte](12288)(i => if i%3==channel then -1 else 0))
  private val red = solid(0)
  private val blue = solid(2)

  test("equal-brightness colors activate distinct sparse cells in each column") {
    val a = Retina.encode(red)
    val b = Retina.encode(blue)
    assertEquals(a.size,12)
    assertEquals(a.map(_ / 32),(0 until 12).toVector)
    assert(a.intersect(b).isEmpty)
  }

  test("a dendritic branch needs coincident input, reinforcement and the correct source") {
    val sources = Vector(1,33,65,97)
    val once = Branch().adapt(sources,Vector(4))
    assert(once.predict(sources).isEmpty)
    val twice = once.adapt(sources,Vector(4))
    assertEquals(twice.predict(sources.take(3)),Vector(4))
    assert(twice.predict(sources.take(2)).isEmpty)
    val weakened = twice.adapt(sources,Vector(9)).adapt(sources,Vector(9))
    assertEquals(weakened.predict(sources),Vector(9))
    assert(weakened.predict(Vector(2,34,66,98)).isEmpty)
  }

  test("two columns recognize a partial view and self-motion disambiguates distant views") {
    val initial = Cortex().observe(red)
    val occluded = Vision(red.rgb.clone())
    for y <- 0 until 64; x <- 0 until 21 do
      val i = (y*64+x)*3
      occluded.rgb(i) = 0
      occluded.rgb(i+2) = -1
    val voted = initial.advance(Motor.Rest,still,Some(occluded))
    assertEquals(voted.votes,Vector(0L,1L,1L))
    assertEquals(voted.traces.size,1)
    val moved = voted.advance(Motor.Forward,Motion(1,0,0),Some(red))
    assertEquals(moved.traces.size,2)
    assertEquals(moved.path.ahead,1.0)
    val bounded = (1 to 140).foldLeft(moved)((c,_) => c.advance(Motor.Forward,Motion(1,0,0),Some(red)))
    assertEquals(bounded.traces.size,Cortex.limit)
  }

  test("prior axons predict before learning and mixed commands do not train a pure transition") {
    def sweep(c: Cortex) = c.advance(Motor.Left,still,Some(blue)).advance(Motor.Right,still,Some(red))
    val ready = sweep(sweep(Cortex().observe(red)))
    assertEquals(ready.scores.predicted,0L)
    val surprise = ready.advance(Motor.Left,still,Some(red))
    assertEquals(surprise.forecast,Retina.encode(blue))
    assertEquals(surprise.scores.hits,0L)
    val expected = ready.advance(Motor.Left,still,Some(blue))
    assertEquals(expected.scores.hits,12L)
    assertEquals(expected.scores.persistence,0.0)
    val mixed = ready.advance(Motor.Right,still,None).advance(Motor.Left,still,Some(blue))
    assertEquals(mixed.forecast,Vector.empty[Int])
    assertEquals(mixed.synapseCount,ready.synapseCount)
  }

  test("closed loop camera sweep beats feature persistence and inspector renders learned edges") {
    val sim = new Simulation(Run.fresh(42))
    for _ <- 1 to 240 do sim.step(Some(Batch.scanMotor(sim.state.tick)))
    val c = sim.state.memory.cortex
    assertEquals(c.frames,121L)
    assertEquals(c.scores.targets,1440L)
    assert(c.scores.coverage > .45)
    assert(c.scores.accuracy > c.scores.persistence+.1)
    assert(Circuit.page(View(sim.state,sim.eye,false,1,None,0)).contains("<line "))
  }

  test("curiosity acts on experience and restores in the middle of a camera interval") {
    val sim = new Simulation(Run.fresh(42))
    sim.setCuriosity(true)
    for _ <- 1 to 101 do sim.step()
    val restored = Codec.load(Codec.save(sim))
    assertEquals(restored.state,sim.state)
    for _ <- 1 to 60 do assertEquals(sim.step(),restored.step())
    assertEquals(restored.state,sim.state)
    val memory = sim.state.memory
    val percept = memory.recent.last.after
    val empty = memory.copy(cortex=Cortex().observe(red))
    val first = Curiosity.select(empty,percept)._1
    val trained = empty.copy(cortex=empty.cortex.advance(first,still,Some(red)))
    assert(Curiosity.select(trained,percept)._1 != first)
  }

  test("a v1 payload ending at the RGB sample upgrades without changing the trajectory") {
    val sim = new Simulation(Run.fresh(42))
    for _ <- 1 to 20 do sim.step()
    val bytes = Codec.save(sim)
    val end = bytes.indexOfSlice(sim.eye)+12288
    assert(end>=12288)
    val legacy = ByteBuffer.wrap(bytes.take(end)).putInt(1).array()
    val upgraded = Codec.load(legacy)
    assertEquals(upgraded.state.memory.cortex,Cortex())
    assertEquals(upgraded.state.scene,sim.state.scene)
    for _ <- 1 to 30 do assertEquals(upgraded.step(),sim.step())
    assert(upgraded.state.memory.cortex.frames > 0)
  }
