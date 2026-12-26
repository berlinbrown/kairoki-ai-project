package kairoki

/** Static, read-only snapshot. Every edge corresponds to one stored synapse. */
object Circuit:
  def page(v: View): String =
    val c = v.run.memory.cortex
    val trace = c.traces.lastOption
    val id = trace.fold("—")(t => s"#${t.id}")
    val projections = trace.toVector.flatMap(_.projections).sortBy(_.motor.ordinal)
    val panels = projections.map { p =>
      val prediction = p.predict(c.active)
      val columns = p.branches.zipWithIndex.map { (branch,col) =>
        val sources = branch.synapses.map(_.axon).distinct.sorted
        val targets = branch.synapses.map(_.cell).distinct.sorted
        def x(ids: Vector[Int], id: Int) = (ids.indexOf(id)+1)*360/(ids.size+1)
        val edges = branch.synapses.sortBy(_.permanence).map { s =>
          val active = c.active.contains(s.axon)
          val connected = s.permanence >= 4
          val color = if !active then "#36514d" else if connected then "#74e1c1" else "#ffc174"
          val width = .5+s.permanence/7.5
          s"""<line x1="${x(sources,s.axon)}" y1="36" x2="${x(targets,s.cell)}" y2="166"
            stroke="$color" stroke-width="$width"><title>Axon ${s.axon} → cell ${s.cell}, permanence ${s.permanence}/15</title></line>"""
        }.mkString
        def nodes(ids: Vector[Int], firing: Vector[Int], y: Int, textY: Int) =
          ids.map { cell =>
            val color = if firing.contains(cell) then "#74e1c1" else "#668680"
            val pos = x(ids,cell)
            val label = if ids.size<=14 then s"""<text x="$pos" y="$textY" text-anchor="middle" fill="$color">$cell</text>""" else ""
            s"""<circle cx="$pos" cy="$y" r="4" fill="$color"><title>Cell $cell</title></circle>$label"""
          }.mkString
        val title = Vector("Left","Center","Right")(col)
        s"""<section>$title · ${branch.synapses.size} synapses
          <svg viewBox="0 0 360 204" role="img" aria-label="$title branch">
          $edges${nodes(sources,c.active,36,20)}${nodes(targets,prediction,166,190)}</svg></section>"""
      }.mkString
      s"""<article><h2>${p.motor} <small>${p.trials} observations · ${prediction.size}/12 predicted</small></h2>
        <div>$columns</div></article>"""
    }.mkString
    val empty = if panels.isEmpty then "<p>No outgoing connections from this view yet. Try Scan for several sweeps and refresh.</p>" else ""
    s"""<!doctype html><html lang="en"><meta charset="utf-8"><title>Kairoki · Axons</title>
      <style>body{max-width:1160px;margin:3% auto;background:#091716;color:#e2eee8;font:15px system-ui}
      a,h1{color:#74e1c1}article{background:#112624;border-radius:14px;padding:18px;margin:18px 0}
      h2{margin:0 0 16px}small{font-size:15px;font-weight:400;color:#afc4bf}
      div{display:grid;grid-template-columns:repeat(3,1fr)}section{text-align:center}svg{display:block;width:100%;font:12px monospace}</style>
      <a href="/">← Field station</a><h1>Axon inspector · view $id</h1>
      <p>Snapshot at tick ${v.run.tick}. Refresh to sample again. Each panel predicts the next frame if that motor is held from the current view.</p>
      <p>Top dots are source cells. Bottom dots are targets. Mint dots show firing inputs and predicted outputs.
      Mint lines carry active connections, amber lines are below threshold and gray sources are inactive.
      Hover over an edge to inspect its permanence.</p>$empty$panels</html>"""
