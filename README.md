# Urban Wildlife Rescue Coordination System

![Last Commit](https://img.shields.io/github/last-commit/Ranuth-Nanvidu/CM2604-OOD-WildLifeRescue-System-CW?style=for-the-badge&logo=github&logoColor=white)

![Java](https://img.shields.io/badge/Java-26%2B-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![JUnit 5](https://img.shields.io/badge/JUnit-5.14-25A162?style=for-the-badge&logo=junit5&logoColor=white)
![IntelliJ IDEA](https://img.shields.io/badge/IntelliJ%20IDEA-000000?style=for-the-badge&logo=intellijidea&logoColor=white)
![Console App](https://img.shields.io/badge/Interface-Console-4D4D4D?style=for-the-badge&logo=windowsterminal&logoColor=white)
![Concurrency](https://img.shields.io/badge/Concurrency-ExecutorService-5382A1?style=for-the-badge&logo=openjdk&logoColor=white)
![CSV Storage](https://img.shields.io/badge/Storage-CSV-217346?style=for-the-badge&logo=files&logoColor=white)
![CM2601](https://img.shields.io/badge/CM2601-Object%20Oriented%20Development-0A66C2?style=for-the-badge)

A Java console application for coordinating urban wildlife rescues. People report animals in distress, the system gives each incident a priority score, finds the rescue teams able to handle it, and tracks the incident until it is completed. Data is saved to CSV files, and a text report of completed and pending incidents can be generated at any time.

Built for **CM2601 – Object Oriented Development** (IIT, Stage 2).

---

## Features

- **Report incidents.** Record the animal type, number of animals, condition, location, immediate danger, equipment needed and the reporter's contact details.
- **Automatic priority scoring.** Every incident gets a score and a level (`CRITICAL`, `HIGH`, `MEDIUM` or `LOW`), with a breakdown showing how the score was reached.
- **Team matching.** Teams are checked on animal type, skills, equipment, availability and workload. Suitable teams are listed best first, and when no team fits the system says why.
- **Status tracking.** Incidents move through `REPORTED → PENDING_ASSIGNMENT → ASSIGNED → IN_PROGRESS → COMPLETED`, and the system enforces the allowed changes.
- **Team management.** Register teams with members, animal categories, skills, equipment, a maximum number of simultaneous incidents and a base location.
- **Concurrent batch jobs.** A thread pool processes a file of incoming reports, recalculates all priorities, and searches teams for every pending incident in parallel.
- **Saving and reports.** Teams and incidents are loaded from CSV at startup and saved after every change. Rescue reports are written as timestamped text files.
- **Error handling.** All custom exceptions share one base class. The menu catches them in one place, shows the message and carries on.

---

## Requirements

- **JDK 11 or later.** The project is configured in IntelliJ IDEA with JDK 26.
- **JUnit 5** (Jupiter 5.14.0) to run the tests. The IntelliJ module already references it from the local Maven repository.

---

## How to Run

> Always run from the **project root folder**, so the program can find `Data/` and `Reports/`.

### IntelliJ IDEA

1. Open the `WildLifeRescueSystem` folder as a project.
2. Make sure a JDK is selected under *File → Project Structure → Project SDK*.
3. Run `src/Main.java`.

### Command line

```bash
# Compile
javac -d out/production/WildLifeRescueSystem $(find src -name "*.java")

# Run (from the project root)
java -cp out/production/WildLifeRescueSystem Main
```

At startup the program:

1. loads `Data/teams.csv`, then `Data/incidents.csv` (teams come first because incidents refer to team IDs),
2. warns about bad rows, duplicates, or incidents assigned to teams that no longer exist,
3. recalculates the priority of every loaded incident in parallel,
4. shows the banner and the main menu.

---

## Main Menu

```
 1. Report incident                      8. Update incident status
 2. View all incidents                   9. Update team status
 3. View incident details               10. Process batch reports (concurrent)
 4. View pending (by priority)          11. Search teams for all pending (concurrent)
 5. View rescue teams                   12. Recalculate all priorities (concurrent)
 6. Register rescue team                13. Generate rescue report
 7. Find & assign team                   0. Save & exit
```

| Option | What it does |
|---|---|
| 1 | Asks for the incident details, calculates its priority, and offers to find a team straight away. |
| 2 / 4 | Shows all incidents, or only pending ones, sorted highest priority first. |
| 3 | Shows full details for one incident, including the priority breakdown. You can type `INC-0001`, `inc-1` or just `1`. |
| 5 / 6 | Lists the teams, or registers a new one. |
| 7 | Lists suitable teams for a pending incident and assigns the one you choose. |
| 8 | Moves an incident to `IN_PROGRESS`, `COMPLETED` or `PENDING_ASSIGNMENT` (the team withdrew). |
| 9 | Marks a team `AVAILABLE` or `UNAVAILABLE`. |
| 10 | Reads a CSV of incoming reports (default `Data/incoming_reports.csv`) and creates the incidents in parallel. |
| 11 | Finds suitable teams for every pending incident in parallel. Nothing is assigned. |
| 12 | Recalculates every incident's priority in parallel and saves. |
| 13 | Writes a report to `Reports/` and prints it. |
| 0 | Saves everything and exits. If saving fails, it asks before exiting without saving. |

At any ID prompt, press **Enter** to cancel and return to the menu.

---

## Priority Scoring

`PriorityCalculator` adds five factors:

| Factor | Points |
|---|---|
| **Condition** | `INJURED` 30 · `TRAPPED` 25 · `ABANDONED` 20 · `DISPLACED` 10 |
| **Immediate danger** | +30 |
| **Animal count** | 4 per animal, capped at 5 animals (max 20) |
| **High-risk location** | +20 if the location mentions *road, highway, construction, river* or *rooftop* |
| **Animal vulnerability** | Depends on the animal type (see below) |

**Level:** score ≥ 70 → `CRITICAL` · ≥ 50 → `HIGH` · ≥ 30 → `MEDIUM` · otherwise `LOW`

### Animal types

Each animal type is a subclass of the abstract `Animal` class and is created through `AnimalFactory`. Each one asks its own extra question when an incident is reported:

| Type | Extra question | Vulnerability | Required skills |
|---|---|---|---|
| `BIRD` | Grounded (unable to fly)? | 10, +5 if grounded | `BIRD_HANDLING` |
| `MAMMAL` | Dependent young involved? | 8, +4 with young | `MAMMAL_HANDLING` |
| `REPTILE` | Venomous, or could it be? (defaults to yes) | 6 | `REPTILE_HANDLING`, plus `VENOM_SAFETY` if venomous |
| `AMPHIBIAN` | Stranded away from water? | 7, +5 if at dehydration risk | `AMPHIBIAN_HANDLING` |

The condition can add a skill too: `TRAPPED` needs `EXTRACTION` and `INJURED` needs `FIRST_AID`.

---

## Team Matching

`TeamMatcher` treats a team as suitable only if **all** of these are true:

1. its status is `AVAILABLE`,
2. its current workload is below its maximum simultaneous incidents,
3. it handles the incident's animal category,
4. it has every required skill,
5. it has every piece of equipment the incident needs.

Suitable teams are ranked by **lowest workload**, then **nearby** (the incident's location mentions the team's base location), then **team ID**. If no team fits, the system lists the reasons each team was rejected.

When a team is assigned, `RescueCoordinator` checks all of the above again under a lock, so two concurrent assignments cannot overload the same team.

---

## Incident Status Lifecycle

| From | Allowed next status |
|---|---|
| `REPORTED` | `PENDING_ASSIGNMENT`, or `ASSIGNED` through *Find & assign team* |
| `PENDING_ASSIGNMENT` | `ASSIGNED` through *Find & assign team* |
| `ASSIGNED` | `IN_PROGRESS`, `COMPLETED`, or `PENDING_ASSIGNMENT` (the team withdrew) |
| `IN_PROGRESS` | `COMPLETED` |
| `COMPLETED` | none (final) |

- A new incident starts as `REPORTED`. If a team search finds no suitable team, it moves to `PENDING_ASSIGNMENT` and can be assigned later, once a team is free.
- `ASSIGNED` is reached only through **Find & assign team**.
- `COMPLETED` frees the team's workload slot, and the incident keeps its team ID for the report.
- `ASSIGNED → PENDING_ASSIGNMENT` means the team withdrew. It frees the slot and clears the team.
- A completed incident cannot be reopened.

---

## Project Structure

```
WildLifeRescueSystem/
├── Data/
│   ├── teams.csv               # Saved rescue teams
│   ├── incidents.csv           # Saved incidents
│   └── incoming_reports.csv    # Sample batch file for menu option 10
├── Reports/                    # Generated rescue reports (rescue_report_<timestamp>.txt)
├── src/
│   ├── Main.java               # Entry point: builds the objects, loads data, starts the menu
│   ├── Concurrency/
│   │   ├── ConcurrentTaskRunner.java   # Shared thread pool; runs the three batch jobs
│   │   ├── ReportProcessor.java        # Callable: parses one incoming report into an incident
│   │   ├── PriorityTask.java           # Runnable: assesses one incident's priority
│   │   └── TeamSearchTask.java         # Callable: finds suitable teams for one incident
│   ├── Exceptions/
│   │   ├── RescueSystemException.java  # Base class of every custom exception
│   │   ├── DuplicateIncidentException.java
│   │   ├── InvalidAnimalCountException.java
│   │   ├── InvalidAnimalTypeException.java
│   │   ├── InvalidPriorityException.java
│   │   ├── InvalidTeamException.java
│   │   ├── MissingEquipmentException.java
│   │   ├── MissingLocationException.java
│   │   └── TeamUnavailableException.java
│   ├── IO/
│   │   ├── CsvParser.java        # Turns CSV lines into model objects (no file access)
│   │   ├── FileManager.java      # Loads and saves CSV files, writes reports
│   │   └── ReportGenerator.java  # Builds the text of the completed/pending report
│   ├── Model/
│   │   ├── Animal/
│   │   │   ├── Animal.java         # Abstract base class
│   │   │   ├── AnimalFactory.java  # Factory: the only place that picks the subclass
│   │   │   ├── Bird.java
│   │   │   ├── Mammal.java
│   │   │   ├── Reptile.java
│   │   │   └── Amphibian.java
│   │   ├── Contactable.java      # Interface for anything that can be contacted
│   │   ├── Person.java           # Abstract base class for people
│   │   ├── Reporter.java         # Person who reports an incident
│   │   ├── TeamMember.java       # Person in a rescue team
│   │   ├── RescueTeam.java
│   │   ├── RescueIncident.java
│   │   └── Equipment.java
│   ├── Service/
│   │   ├── RescueCoordinator.java  # Main business logic (facade used by the UI)
│   │   ├── IncidentManager.java    # In-memory, thread-safe store of incidents and teams
│   │   ├── PriorityCalculator.java # Priority score and level
│   │   └── TeamMatcher.java        # Team suitability and ranking
│   ├── UI/
│   │   ├── ConsoleMenu.java        # Menu loop and screens
│   │   └── InputHelper.java        # Validated console input
│   └── Util/
│       ├── Constants.java          # Statuses, priority levels, conditions
│       └── IdGenerator.java        # Thread-safe INC-0001 style ID generator
└── test/
    ├── Concurrency/
    │   ├── ConcurrencySafetyTest.java
    │   └── ConcurrentTaskRunnerTest.java
    ├── IO/FileManagerTest.java
    ├── Model/Animal/AnimalFactoryTest.java
    ├── Service/
    │   ├── PriorityCalculatorTest.java
    │   ├── RescueCoordinatorTest.java
    │   └── TeamMatcherTest.java
    └── TestSupport/TestData.java   # Shared test fixtures
```

---

## Object-Oriented Design

| Concept | Where it is used |
|---|---|
| **Abstraction** | Abstract `Animal` (`getCategory()`, `getRequiredSkills()`, `getVulnerabilityScore()`) and abstract `Person` (`getRole()`). |
| **Inheritance** | `Bird`, `Mammal`, `Reptile` and `Amphibian` extend `Animal`. `Reporter` and `TeamMember` extend `Person`. All custom exceptions extend `RescueSystemException`. |
| **Polymorphism** | `PriorityCalculator` calls `animal.getVulnerabilityScore()` without knowing the subclass. `Person.toString()` calls the overridden `getRole()`. |
| **Interfaces** | `Contactable` is implemented by both `Reporter` and `RescueTeam`, which are otherwise unrelated. `Comparable<RescueIncident>` sorts incidents by priority. `AutoCloseable` lets `ConcurrentTaskRunner` shut its thread pool down with try-with-resources. `Runnable` and `Callable` are used for the concurrent tasks. |
| **Encapsulation** | Private fields with validated constructors and setters. Invalid data is rejected with a custom exception. Collections are returned as unmodifiable copies. |
| **Overloading** | Several constructors on the animal, person, team and task-runner classes. `AnimalFactory.create(type, count)` and `create(type, count, specialCondition)`. |
| **Design patterns** | **Factory** (`AnimalFactory`), **Facade** (`RescueCoordinator`), and **Dependency injection**: `Main` builds every collaborator and passes it in, so each class can be tested on its own. |

---

## Concurrency

`ConcurrentTaskRunner` owns one fixed thread pool (4 workers by default) that all the batch jobs reuse:

| Job | Task class | Type |
|---|---|---|
| Process incoming reports | `ReportProcessor` | `Callable<RescueIncident>` |
| Recalculate priorities | `PriorityTask` | `Runnable` |
| Search teams for pending incidents | `TeamSearchTask` | `Callable<List<RescueTeam>>` |

Each job submits all of its tasks, keeps the `Future`s and waits for each one, with a time limit per task. **A failed task does not stop the others.** Its error is collected in a `BatchResult` and shown to the user.

Thread safety:

- `IncidentManager` stores incidents and teams in `ConcurrentHashMap`s.
- `IdGenerator` gives out unique incident IDs safely across threads.
- `RescueIncident` and `RescueTeam` use `synchronized` methods for their changeable state.
- `RescueTeam.takeIncident()` checks the workload limit again under the lock, so a team cannot be over-assigned.
- `FileManager` save methods are `synchronized`. Each save writes a temporary file and then renames it over the real one, so a crash mid-save cannot leave a half-written CSV.

---

## Data Files

All files are UTF-8 CSVs with a header row. Lists inside a field are separated with `;`. Lines starting with `#` are ignored, and so is a byte-order mark added by Excel.

### `Data/teams.csv`

```
teamId,members,animalCategories,skills,equipment,status,maxSimultaneous,currentWorkload,baseLocation
T01,M01:Oliver Grant:0771234567:TEAM_LEAD;M02:...,BIRD;MAMMAL,BIRD_HANDLING;CLIMBING;FIRST_AID,LADDER;NET,AVAILABLE,2,1,"Colombo 03, Kollupitiya"
```

Members are written as `memberId:name:contact:specialisation`. The first member is the team lead and the team's contact.

### `Data/incidents.csv`

```
incidentId,animalType,animalCount,specialCondition,condition,location,immediateDanger,specialRequirements,reporterName,reporterContact,reporterEmail,reporterIsStaff,priorityScore,priorityLevel,status,assignedTeamId,reportedAt
```

### `Data/incoming_reports.csv` (batch input for option 10)

```
animalType,count,specialCondition,condition,location,immediateDanger,specialRequirements,reporterName,reporterContact,reporterEmail,reporterIsStaff
BIRD,1,true,INJURED,"Bambalapitiya, Duplication Road",true,ANIMAL_CARRIER,Amelia Scott,0771212121,,false
```

Rows that fail validation are reported by line number and skipped. The other rows are still processed.

### `Reports/rescue_report_<yyyy-MM-dd_HHmmss>.txt`

The report has a summary of incident counts by status, a count of pending incidents by priority level, and tables of the completed and pending incidents.

---

## Testing

The unit tests use **JUnit 5** and live in `test/`:

| Test class | Covers |
|---|---|
| `AnimalFactoryTest` | Creating each animal type, ignoring case and spaces, rejecting unknown types and invalid counts |
| `PriorityCalculatorTest` | Each scoring factor, the level thresholds, and the score explanation |
| `TeamMatcherTest` | Suitability rules, the reasons a team is rejected, and the ranking order |
| `RescueCoordinatorTest` | Reporting, assignment checks, status changes, freeing the workload slot, and saving |
| `FileManagerTest` | Saving and loading CSVs, malformed rows, and report generation |
| `ConcurrentTaskRunnerTest` | The three batch jobs, collecting failures, and shutting down |
| `ConcurrencySafetyTest` | Many threads at once (20 threads, 200 incidents): unique IDs, no team over-assigned, one copy kept when the same incident ID is added repeatedly, and a team released once when an incident is completed twice |

**To run the tests in IntelliJ:** right-click the `test` folder and choose *Run 'All Tests'*.

---

## Author

**Ranuth Nanvidu** [(@Ranuth-Nanvidu)](https://github.com/Ranuth-Nanvidu),

BSc (Hons) Artificial Intelligence and Data Science, IIT / Robert Gordon University.