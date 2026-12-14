package everyui.health

import everyui.health.HealthFailure.*
import scala.collection.mutable
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The reading's rules over Health Connect (HealthReader), through a client that answers as the library would
  * (ConnectClient): every page of a read in order, an empty range read as nothing, a page token given again stopping
  * the read; changes with their next token, an expired token and one the library refuses answered HealthTokenExpired;
  * what the library throws as a HealthFailure; and medical records, every page, with their sources read once. */
class HealthReaderSpec extends AnyWordSpec with Matchers {
  private def step(id: String, time: Long): ConnectRecord =
    ConnectRecord(HealthType.Steps, id, time, time + 60000L, "com.example.tracker", None, 2, time, amount = 10.0)

  /** A client whose answers are set for each call, and which keeps what it was asked. */
  private class Fake extends ConnectClient {
    var heldAnswer: Either[Throwable, Set[String]] = Right(Set.empty)
    var pages: Map[Option[String], Either[Throwable, ConnectPage]] = Map.empty
    var tokenAnswer: Either[Throwable, String] = Right("token-1")
    var changesAnswer: Either[Throwable, ConnectChanges] = Right(ConnectChanges(Nil, Nil, "token-2", false, false))
    var medicalPages: Map[Option[String], Either[Throwable, ConnectMedicalPage]] = Map.empty
    var sourcesAnswer: Either[Throwable, List[MedicalSource]] = Right(Nil)
    val asked: mutable.Buffer[String] = mutable.Buffer.empty

    def held(done: Either[Throwable, Set[String]] => Unit): Unit = done(heldAnswer)

    def readPage(kind: HealthType, from: Long, to: Long, page: Option[String],
                 done: Either[Throwable, ConnectPage] => Unit): Unit = {
      asked += s"read $kind $from $to ${page.getOrElse("-")}"
      done(pages(page))
    }

    def changesToken(kinds: Set[HealthType], done: Either[Throwable, String] => Unit): Unit = {
      asked += "token " + kinds.map(_.toString).toSeq.sorted.mkString(",")
      done(tokenAnswer)
    }

    def changes(token: String, done: Either[Throwable, ConnectChanges] => Unit): Unit = {
      asked += "changes " + token
      done(changesAnswer)
    }

    def medicalPage(kind: MedicalType, page: Option[String], done: Either[Throwable, ConnectMedicalPage] => Unit): Unit = {
      asked += s"medical $kind ${page.getOrElse("-")}"
      done(medicalPages(page))
    }

    def medicalSources(ids: List[String], done: Either[Throwable, List[MedicalSource]] => Unit): Unit = {
      asked += "sources " + ids.mkString(",")
      done(sourcesAnswer)
    }
  }

  private def answer[T](run: (Either[HealthFailure, T] => Unit) => Unit): Either[HealthFailure, T] = {
    var got: Option[Either[HealthFailure, T]] = None
    var times = 0
    run { a =>
      got = Some(a)
      times += 1
    }
    times shouldBe 1
    got.get
  }

  "A read" should {
    "read every page, in order, until there is no next" in {
      val fake = new Fake
      fake.pages = Map(
        None -> Right(ConnectPage(List(step("a", 0L), step("b", 1L)), Some("p2"))),
        Some("p2") -> Right(ConnectPage(List(step("c", 2L)), Some("p3"))),
        Some("p3") -> Right(ConnectPage(List(step("d", 3L)), None)))
      val read = answer[List[HealthRecord]](d => new HealthReader(fake).read(HealthType.Steps, 0L, 100000L, d))
      read.map(_.map(_.id)) shouldBe Right(List("a", "b", "c", "d"))
      fake.asked shouldBe Seq("read Steps 0 100000 -", "read Steps 0 100000 p2", "read Steps 0 100000 p3")
    }

    "take an empty next page token as the last page" in {
      val fake = new Fake
      fake.pages = Map(None -> Right(ConnectPage(List(step("a", 0L)), Some(""))))
      answer[List[HealthRecord]](d => new HealthReader(fake).read(HealthType.Steps, 0L, 10L, d)).map(_.size) shouldBe Right(1)
      fake.asked.size shouldBe 1
    }

    "stop where the library gives the same page token again" in {
      val fake = new Fake
      fake.pages = Map(None -> Right(ConnectPage(List(step("a", 0L)), Some("p2"))),
        Some("p2") -> Right(ConnectPage(List(step("b", 1L)), Some("p2"))))
      answer[List[HealthRecord]](d => new HealthReader(fake).read(HealthType.Steps, 0L, 10L, d)).map(_.map(_.id)) shouldBe
        Right(List("a", "b"))
      fake.asked.size shouldBe 2
    }

    "read nothing, asking nothing, for an empty or backwards range" in {
      val fake = new Fake
      answer[List[HealthRecord]](d => new HealthReader(fake).read(HealthType.Steps, 10L, 10L, d)) shouldBe Right(Nil)
      answer[List[HealthRecord]](d => new HealthReader(fake).read(HealthType.Steps, 10L, 5L, d)) shouldBe Right(Nil)
      fake.asked shouldBe empty
    }

    "answer what the library threw as a failure, on any page" in {
      val fake = new Fake
      fake.pages = Map(None -> Right(ConnectPage(List(step("a", 0L)), Some("p2"))),
        Some("p2") -> Left(new SecurityException("Caller doesn't have android.permission.health.READ_STEPS")))
      answer[List[HealthRecord]](d => new HealthReader(fake).read(HealthType.Steps, 0L, 10L, d)) shouldBe
        Left(HealthNotGranted("Caller doesn't have android.permission.health.READ_STEPS"))
      fake.pages = Map(None -> Left(new IllegalStateException("rate limited")))
      answer[List[HealthRecord]](d => new HealthReader(fake).read(HealthType.Steps, 0L, 10L, d)) shouldBe
        Left(HealthError("rate limited"))
      // a read's IllegalArgumentException is not a changes token's
      fake.pages = Map(None -> Left(new IllegalArgumentException()))
      answer[List[HealthRecord]](d => new HealthReader(fake).read(HealthType.Steps, 0L, 10L, d)) shouldBe
        Left(HealthError("IllegalArgumentException"))
    }
  }

  "What is granted" should {
    "be read from the permissions held" in {
      val fake = new Fake
      fake.heldAnswer = Right(Set("android.permission.health.READ_STEPS"))
      answer[HealthGrants](d => new HealthReader(fake).granted(d)) shouldBe
        Right(HealthGrants(Set(HealthType.Steps), Set.empty, background = false, history = false))
      fake.heldAnswer = Left(new RuntimeException("not reached"))
      answer[HealthGrants](d => new HealthReader(fake).granted(d)) shouldBe Left(HealthError("not reached"))
    }
  }

  "Changes" should {
    "take a token for the types asked, and refuse to take one for none" in {
      val fake = new Fake
      answer[String](d => new HealthReader(fake).changesToken(Set(HealthType.Weight, HealthType.Sleep), d)) shouldBe
        Right("token-1")
      fake.asked shouldBe Seq("token Sleep,Weight")
      answer[String](d => new HealthReader(fake).changesToken(Set.empty, d)).isLeft shouldBe true
      fake.asked.size shouldBe 1
    }

    "give what was written and deleted, the next token and whether more wait" in {
      val fake = new Fake
      fake.changesAnswer = Right(ConnectChanges(List(step("a", 0L)), List("gone-1", "gone-2"), "token-2", true, false))
      answer[HealthChanges](d => new HealthReader(fake).changes("token-1", d)) match {
        case Right(c) =>
          c.upserted.map(_.id) shouldBe List("a")
          c.upserted.head shouldBe a[HealthRecord.StepsRecord]
          c.deleted shouldBe List("gone-1", "gone-2")
          c.next shouldBe "token-2"
          c.hasMore shouldBe true
        case other => fail("no changes: " + other)
      }
      fake.asked shouldBe Seq("changes token-1")
    }

    "answer an expired token as expired, as one the library refuses, and an empty one" in {
      val fake = new Fake
      fake.changesAnswer = Right(ConnectChanges(Nil, Nil, "", false, true))
      answer[HealthChanges](d => new HealthReader(fake).changes("old", d)) shouldBe Left(HealthTokenExpired)
      fake.changesAnswer = Left(new IllegalArgumentException("Invalid token"))
      answer[HealthChanges](d => new HealthReader(fake).changes("bad", d)) shouldBe Left(HealthTokenExpired)
      answer[HealthChanges](d => new HealthReader(fake).changes("", d)) shouldBe Left(HealthTokenExpired)
      fake.changesAnswer = Left(new SecurityException("no background read"))
      answer[HealthChanges](d => new HealthReader(fake).changes("t", d)) shouldBe Left(HealthNotGranted("no background read"))
    }
  }

  "Medical records" should {
    val condition = ConnectMedical("c1", 7, "src-1", 4, """{"resourceType":"Condition"}""", "4.0.1")
    val other = ConnectMedical("c2", 7, "src-2", 4, """{"resourceType":"Condition"}""", "4.0.1")
    val source = MedicalSource("src-1", "com.example.clinic", "Clinic", "https://fhir.example.com", "4.0.1", None)

    "read every page, then each source once" in {
      val fake = new Fake
      fake.medicalPages = Map(None -> Right(ConnectMedicalPage(List(condition), Some("m2"))),
        Some("m2") -> Right(ConnectMedicalPage(List(other, condition.copy(id = "c3")), None)))
      fake.sourcesAnswer = Right(List(source))
      val read = answer[List[MedicalRecord]](d => new HealthReader(fake).readMedical(MedicalType.Conditions, d))
      read.map(_.map(r => r.id -> r.source.id)) shouldBe Right(List("c1" -> "src-1", "c2" -> "src-2", "c3" -> "src-1"))
      read.map(_.head.source) shouldBe Right(source)
      read.map(_.head.resourceType) shouldBe Right("Condition")
      fake.asked shouldBe Seq("medical Conditions -", "medical Conditions m2", "sources src-1,src-2")
    }

    "still give the records where their sources cannot be read" in {
      val fake = new Fake
      fake.medicalPages = Map(None -> Right(ConnectMedicalPage(List(condition), None)))
      fake.sourcesAnswer = Left(new RuntimeException("no sources"))
      answer[List[MedicalRecord]](d => new HealthReader(fake).readMedical(MedicalType.Conditions, d))
        .map(_.map(_.source)) shouldBe Right(List(MedicalSource.known("src-1")))
    }

    "answer what the library threw as a failure" in {
      val fake = new Fake
      fake.medicalPages = Map(None -> Left(new SecurityException("not granted")))
      answer[List[MedicalRecord]](d => new HealthReader(fake).readMedical(MedicalType.Vaccines, d)) shouldBe
        Left(HealthNotGranted("not granted"))
    }
  }
}
