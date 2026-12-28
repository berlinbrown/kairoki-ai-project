package kairoki.console

import kairoki.SequenceLab
import kairoki.neural.Population
import java.nio.file.{Files,FileAlreadyExistsException}
import java.io.ByteArrayOutputStream

class NeuralSuite extends munit.FunSuite:
  test("live training keeps time across repeated sequence changes") {
    val live = new SequenceLab.Live(42)
    val rows = Vector.fill(31)(live.advance())
    assertEquals(rows.map(_.ms),Vector.tabulate(31)(i => (i+1)*1000L))
    assertEquals(rows.map(_.sequence).distinct,Vector(SequenceLab.original,SequenceLab.changed))
    assertEquals(rows(14).sequence,SequenceLab.original)
    assertEquals(rows(15).sequence,SequenceLab.changed)
    assertEquals(rows.last.sequence,SequenceLab.original)
    assert(rows.forall(_.excitatorySpikes>0))
  }

  test("seeded connectivity has no self edges, duplicates or sign inversions") {
    val net = new Population()
    for id <- 0 until Population.size do
      val edges = net.outgoing(id)
      assertEquals(edges.map(_.target).distinct.size,20)
      assert(!edges.exists(_.target==id))
      assert(edges.forall(s => (s.weight>0)==net.neuron(id).excitatory))
    net.step(100)
    assertEquals(net.spikes(),0L)
    net.present('A')
    assert(net.spikes(0,800)>=64)
    assert(net.spikes(800)>0)
  }

  test("Experiment 001 learns, retains, adapts and compares matched frozen projections") {
    val results = SequenceLab.trial(42,true)
    val control = SequenceLab.trial(42,false)
    assertEquals(results.last.ms,60000L)
    assertEquals(results.map(_.ms),control.map(_.ms))
    assertEquals(results.head.copy(learning=false),control.head)
    assert(control.forall(_.strengthened==0))
    assertEquals(control(2).hits,control.head.hits)
    assertEquals(results(2).hits,6)
    assertEquals(results(3).partial,6)
    assert(results(3).hits>control(3).hits)
    assert(results(5).hits>results(4).hits)
    assertEquals(results(5).hits,6)
    assert(results.last.hits<results(3).hits)
  }

  test("sequence prediction improves for multiple seeds and a different alphabet") {
    for seed <- List(1L,13L,84L) do
      val net = new Population(seed)
      val seq = "QXJTKZ"
      def hits = seq.zip(seq.tail + seq.head).count((a,b) => net.predict(a).head._1==b)
      val baseline = hits
      net.train(seq,30)
      assert(hits>baseline && hits>=5)
      val frozen = net.predict('Q')
      net.learning = false
      net.train("QWERTY",10)
      assertEquals(net.predict('Q'),frozen)
  }

  test("checkpoint restores pending timing, learned weights, seed and plasticity") {
    val dir = Files.createTempDirectory("neural-suite")
    val checkpoint = dir.resolve("a.knl")
    val original = new Population(98)
    original.train("XYZ",5)
    original.learning = false
    original.save(checkpoint)
    intercept[FileAlreadyExistsException](original.save(checkpoint))
    val loaded = Population.load(checkpoint)
    assert(!loaded.learning)
    assertEquals(loaded.seed,98L)
    for net <- List(original,loaded) do
      net.learning = true
      net.train("ZXY",6)
    val a = dir.resolve("b.knl")
    val b = dir.resolve("c.knl")
    original.save(a)
    loaded.save(b)
    assertEquals(Files.mismatch(a,b),-1L)
    val wrong = Files.writeString(dir.resolve("wrong.knl"),"invalid")
    intercept[IllegalArgumentException](Population.load(wrong))
  }

  test("console commands inspect, reset and reject invalid input") {
    val output = new ByteArrayOutputStream()
    Console.withOut(output) {
      val session = new ConsoleSession(42)
      assert(session.execute("train ABCDEF 20"))
      assert(session.execute("predict C 32"))
      assert(session.execute("neuron 184"))
      assert(session.execute("reset 12"))
      intercept[IllegalArgumentException](session.execute("train AB1 50"))
      intercept[IllegalArgumentException](session.execute("step -1"))
      assert(!session.execute("quit"))
    }
    val log = output.toString
    assert(log.contains("Cell 184"))
    assert(log.contains("seed=12 time=0 ms"))
  }
