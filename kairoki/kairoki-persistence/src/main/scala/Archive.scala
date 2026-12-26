package kairoki

import java.nio.file.{Files, Path}
import java.sql.DriverManager
import scala.util.Using

class Archive(root: Path, id: String) extends AutoCloseable:
  require(java.util.UUID.fromString(id).toString == id)
  private val directory = Files.createDirectories(root.resolve(id))
  // sbt can reload this module after DriverManager's one-time service discovery.
  Class.forName("org.sqlite.JDBC")
  private val db = DriverManager.getConnection("jdbc:sqlite:" + directory.resolve("brain.sqlite"))
  Using.resource(db.createStatement()) { s =>
    s.execute("PRAGMA journal_mode=WAL")
    s.execute("CREATE TABLE IF NOT EXISTS snapshots(name TEXT PRIMARY KEY, state BLOB)")
    s.execute("""CREATE TABLE IF NOT EXISTS experiences(
      entry INTEGER PRIMARY KEY, tick INTEGER, motor TEXT, manual INTEGER, detail BLOB)""")
  }

  def read(name: String): Option[Simulation] =
    Using.resource(db.prepareStatement("SELECT state FROM snapshots WHERE name=?")) { q =>
      q.setString(1,name)
      Using.resource(q.executeQuery())(rs => Option.when(rs.next())(Codec.load(rs.getBytes(1))))
    }

  def save(sim: Simulation, name: String = "latest", event: Option[Experience] = None): Unit =
    require(sim.state.memory.id == id)
    db.setAutoCommit(false)
    try
      event.foreach { e =>
        Using.resource(db.prepareStatement("INSERT INTO experiences(tick,motor,manual,detail) VALUES(?,?,?,?)")) { q =>
          q.setLong(1,e.decision.sequence)
          q.setString(2,e.decision.action.toString)
          q.setBoolean(3,e.decision.manual)
          q.setBytes(4,Codec.event(e))
          q.executeUpdate()
        }
      }
      Using.resource(db.prepareStatement("INSERT OR REPLACE INTO snapshots VALUES(?,?)")) { q =>
        q.setString(1,name)
        q.setBytes(2,Codec.save(sim))
        q.executeUpdate()
      }
      db.commit()
    catch
      case error: Throwable =>
        db.rollback()
        throw error
    finally db.setAutoCommit(true)

  def close(): Unit = db.close()
