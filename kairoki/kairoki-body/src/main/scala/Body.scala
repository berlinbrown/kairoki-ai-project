package kairoki

case class Meal(amount: Double, fuel: Double, water: Double, toxin: Double)
case class Bolus(meal: Meal, elapsed: Double = 0)
case class Body(vitals: Vitals = Vitals(), gut: Vector[Bolus] = Vector.empty, spent: Double = 0):
  def alive = vitals.health > 0
  def canEat = alive && vitals.fullness <= 80
  def advance(dt: Double, action: Motor, intake: Option[Meal]): Body =
    require(dt > 0 && dt <= 1)
    if !alive then return this
    val v = vitals
    def bound(x: Double) = x.max(0).min(100)
    val cost = dt * (action match
      case Motor.Forward => 0.45
      case Motor.Rest => 0.055
      case _ => 0.18)
    val digesting = gut ++ intake.filter(_ => canEat).map(Bolus(_))
    def converted(f: Meal => Double) =
      digesting.map(b => f(b.meal) * dt.min(10 - b.elapsed) / 10).sum
    val remaining = digesting.map(b => b.copy(elapsed = b.elapsed + dt)).filter(_.elapsed < 10)
    val pain = bound(v.pain - dt * 2 + digesting.filter(b => b.elapsed < 3 && b.elapsed + dt >= 3).map(_.meal.toxin).sum)
    val energy = bound(v.energy - cost + converted(_.fuel))
    val water = bound(v.hydration - dt * 0.16 + converted(_.water))
    val hunger = bound(v.hunger + dt * 0.18 - converted(_.fuel))
    val fatigue = bound(v.fatigue + (if action == Motor.Rest then -2 * dt else cost))
    val damage = (if energy == 0 || water == 0 || hunger == 100 then 4 else 0) +
      (if fatigue == 100 then 0.5 else 0) + pain * 0.025
    Body(Vitals(energy, hunger, water, remaining.map(b => b.meal.amount * (1 - b.elapsed / 10)).sum,
      fatigue, pain, bound(v.health - damage * dt)), remaining, spent + cost)
