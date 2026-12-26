package kairoki

/** Read-only queries over one immutable brain snapshot. */
case class Mind(memory: Memory, depth: Int):
  private val choices = memory.rehearse(depth)
  private val unknown = Motor.values.filterNot(m => choices.exists(_.motor==m))
  private val code = memory.context.fold("null")(_.code.toString)
  private def actions(ms: Iterable[Motor]) = ms.map(m => s""""$m"""").mkString("[",",","]")

  def json: String =
    val rows = choices.map { a =>
      s"""{"motor":"${a.motor}","samples":${a.samples},"immediate":${a.immediate},"value":${a.value},"likely":${a.likely.code},"probability":${a.probability},"route":${actions(a.route)}}"""
    }.mkString("[",",","]")
    s"""{"v":1,"id":"${memory.id}","tick":${memory.age},"context":$code,"depth":$depth,"alternatives":$rows,"unknown":${actions(unknown.toVector)}}"""

  def page: String =
    val tabs = (1 to Rehearsal.maxHorizon).map { n =>
      val selected = if n==depth then "selected" else ""
      s"""<a class="$selected" href="/mind?depth=$n">$n</a>"""
    }.mkString
    val rows = choices.map { a =>
      val steps = a.route.map(m => s"<b>$m</b>").mkString(" → ")
      val tint = if a.value>=0 then "positive" else "negative"
      val immediate = f"${a.immediate}%+.5f"
      val score = f"${a.value}%+.5f"
      val frequency = f"${a.probability*100}%.0f%%"
      s"""<tr><td>${a.motor}</td><td>${a.samples}</td><td>$immediate</td><td class="$tint">$score</td>
      <td>#${a.likely.code} · $frequency</td><td>$steps</td></tr>"""
    }.mkString
    val empty = if choices.isEmpty then
      "<p>No actions recorded in this state. Run Plan for several seconds, pause, then refresh.</p>" else ""
    val missing = if unknown.isEmpty then "All seven actions sampled." else "Untried here · "+unknown.mkString(", ")
    val model = memory.model
    val state = if code=="null" then "Awaiting first signal" else s"State #$code"
    def average(sum: Double) = if model.tested==0 then "—" else f"${sum/model.tested}%.5f"
    s"""<!doctype html><html lang="en"><meta charset="utf-8"><title>Kairoki · Internal rehearsal</title>
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <style>
    body{background:#091716;color:#e2eee8;margin:4% auto;width:min(94%,1180px);font:15px system-ui}
    a,.positive{color:#7be6c1}.negative{color:#f6ba70}h1{font-size:32px;margin-bottom:8px}
    p,small{color:#b4cdc6;line-height:1.65}header,nav{display:flex;align-items:center;gap:10px;flex-wrap:wrap}
    header{justify-content:space-between}nav{margin:24px 0}nav a,b{background:#233d39;padding:7px 11px;border-radius:5px;text-decoration:none}
    b{font-weight:400;display:inline-block;margin:3px 0}.selected{background:#7be6c1;color:#091716}
    section{padding:18px;background:#112624;border-radius:12px;overflow:auto}
    table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums;text-align:left}
    td,th{padding:12px 10px;border-bottom:1px solid #294440;white-space:nowrap}
    th{color:#91b5ac;font-size:12px;text-transform:uppercase;letter-spacing:1px}
    </style><header><a href="/">← Field station</a><small>SNAPSHOT &nbsp; / &nbsp; TICK ${memory.age}</small></header>
    <h1>Internal rehearsal</h1>
    <p>$state &nbsp; · &nbsp; ${model.edges.size} remembered transitions &nbsp; · &nbsp; ${model.tested} scored observations</p>
    <nav>Look ahead in ticks &nbsp; $tabs</nav>
    <section><table><thead><tr><th>Action</th><th>Trials</th><th>First tick</th><th>Total relief</th>
    <th>Likely next state</th><th>Example sequence</th></tr></thead><tbody>$rows</tbody></table>$empty<p>$missing</p></section>
    <p>Positive relief means lower physiological demand. Total relief averages learned outcomes and discounts later ticks.
    Each example follows the most frequent successor. Unknown actions have no estimate.</p>
    <p>Mean absolute error for one tick &nbsp; · &nbsp; Model ${average(model.error)} &nbsp; / &nbsp; No change ${average(model.noChangeError)}</p>
    <p>Pause the field station to hold the same state while comparing depths. This page never advances time.
    Plan uses four ticks and sometimes explores. <a href="/v1/mind?depth=$depth">View JSON</a></p></html>"""
