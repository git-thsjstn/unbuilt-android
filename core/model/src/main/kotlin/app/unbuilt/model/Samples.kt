package app.unbuilt.model

/**
 * Hand-authored sample teardowns. They let the app be explored without any API key
 * and give the test-suite realistic data. Dimensions are typical published values,
 * rounded, and are marked as estimates.
 */
object Samples {

    private fun v(x: Number, y: Number, z: Number) = Vec3(x.toDouble(), y.toDouble(), z.toDouble())

    private class PartsBuilder {
        val parts = mutableListOf<Part>()
        var order = 0
        fun p(
            id: String, name: String, layer: String, shape: Shape,
            size: Vec3, pos: Vec3 = Vec3.ZERO, rot: Vec3 = Vec3.ZERO,
            color: String, material: String, function: String,
            explode: Vec3 = Vec3.ZERO, shell: Boolean = false, wall: Double = 0.0,
            parent: String = "", specs: List<Spec> = emptyList(), massG: Double = 0.0, confidence: Double = 0.7,
        ) {
            parts += Part(
                id = id, name = name, parentId = parent, layer = layer, function = function, material = material,
                shape = shape, sizeMm = size, positionMm = pos, rotationDeg = rot, explode = explode,
                explodeOrder = order++, color = color, isShell = shell, wallMm = wall, specs = specs,
                massG = massG, confidence = confidence,
            )
        }
    }

    private fun parts(block: PartsBuilder.() -> Unit) = PartsBuilder().apply(block).parts.toList()
    private fun s(k: String, value: String, unit: String = "") = Spec(k, value, unit)

    val watch: Teardown = Teardown(
        subject = Subject(
            name = "Automatic mechanical wristwatch",
            commonName = "Wristwatch",
            category = Category.TECH,
            summary = "A self-winding watch: a swinging rotor winds the mainspring, whose stored energy is released in tiny, " +
                "even steps by the escapement and balance wheel, turning the hands at a steady rate.",
            confidence = 0.86,
            funFacts = listOf(
                "A typical balance wheel beats 28,800 times per hour — eight ticks every second.",
                "Synthetic rubies are used as bearings because they are hard and nearly frictionless.",
                "The hairspring is often thinner than a human hair.",
            ),
        ),
        classification = Classification(
            system = "Product taxonomy",
            ranks = listOf(
                Rank("Segment", "Consumer goods"), Rank("Family", "Personal accessories"),
                Rank("Class", "Timepieces"), Rank("Commodity", "Wristwatch"), Rank("Variant", "Mechanical, self-winding"),
            ),
        ),
        envelope = Envelope(44.0, 47.0, 12.0, MeasureSource.AI_ESTIMATE, 8.0),
        parts = parts {
            val axisZ = v(90, 0, 0)
            p("case", "Case middle", "Case", Shape.CYLINDER, v(40, 10, 40), v(0, 0, 0), axisZ, "#B8BEC6", "316L stainless steel",
                "Protects the movement and carries the lugs and crown.", v(0, 0, 0), shell = true, wall = 2.0,
                specs = listOf(s("Water resistance", "100", "m")), massG = 38.0, confidence = 0.8)
            p("bezel", "Bezel", "Case", Shape.TORUS, v(41, 2.5, 41), v(0, 0, 5), axisZ, "#9097A0", "Stainless steel",
                "Holds the crystal and frames the dial.", v(0, 0, 0.9))
            p("crystal", "Crystal", "Case", Shape.CYLINDER, v(34, 2.2, 34), v(0, 0, 5.4), axisZ, "#CFE8F5", "Sapphire",
                "Scratch-resistant window over the dial.", v(0, 0, 1.2), specs = listOf(s("Hardness", "9", "Mohs")))
            p("dial", "Dial", "Dial & hands", Shape.CYLINDER, v(33, 0.5, 33), v(0, 0, 3.4), axisZ, "#1F2A44", "Lacquered brass",
                "Carries the indices the hands point to.", v(0, 0, 0.7))
            p("hour_hand", "Hour hand", "Dial & hands", Shape.PLATE, v(2.2, 9, 0.3), v(-2.2, 3.8, 4.0), v(0, 0, 30), "#E8E8E8", "Polished steel",
                "Shows the hour.", v(0, 0, 0.85))
            p("minute_hand", "Minute hand", "Dial & hands", Shape.PLATE, v(1.6, 14, 0.3), v(6.1, 3.5, 4.3), v(0, 0, -60), "#E8E8E8", "Polished steel",
                "Shows the minutes.", v(0, 0, 1.0))
            p("mainplate", "Mainplate", "Movement", Shape.CYLINDER, v(28, 2.5, 28), v(0, 0, 1.6), axisZ, "#D4AF37", "Rhodium-plated brass",
                "Foundation all the wheels and bridges are mounted on.", v(0, 0, 0.3), specs = listOf(s("Jewels", "25")))
            p("barrel", "Mainspring barrel", "Power", Shape.CYLINDER, v(10, 2.5, 10), v(-5.5, 4.5, -0.6), axisZ, "#C0A062", "Brass with steel spring",
                "Stores energy in a coiled mainspring.", v(-0.4, 0.4, 0), specs = listOf(s("Power reserve", "42", "h")))
            p("gear_train", "Going train", "Going train", Shape.CYLINDER, v(7, 0.4, 7), v(0, 0, 0.3), axisZ, "#E0B65A", "Brass",
                "Steps the barrel's slow turn up to the escape wheel.", v(0, 0, 0))
            p("escape_wheel", "Escape wheel", "Escapement", Shape.CYLINDER, v(4.5, 0.3, 4.5), v(2.0, -7.0, -1.4), axisZ, "#9AA4B2", "Hardened steel",
                "Releases energy one tooth at a time.", v(0.1, -0.4, 0))
            p("pallet_fork", "Pallet fork", "Escapement", Shape.PLATE, v(5, 1.2, 0.4), v(4.0, -6.6, -1.8), v(0, 0, 30), "#7F8C8D", "Steel with ruby pallet stones",
                "Locks and unlocks the escape wheel in rhythm with the balance.", v(0.3, -0.3, 0))
            p("balance_wheel", "Balance wheel", "Escapement", Shape.TORUS, v(10, 0.6, 10), v(6.0, -6.0, -2.2), axisZ, "#D35400", "Glucydur (beryllium bronze)",
                "The oscillator: swings back and forth at a fixed rate.", v(0.5, -0.5, -0.2), specs = listOf(s("Frequency", "4", "Hz")))
            p("hairspring", "Hairspring", "Escapement", Shape.CYLINDER, v(6, 0.3, 6), v(6.0, -6.0, -2.8), axisZ, "#5DADE2", "Nivarox alloy",
                "Returns the balance wheel; sets the beat rate.", v(0.55, -0.55, -0.4))
            p("rotor", "Winding rotor", "Self-winding", Shape.CYLINDER, v(26, 1.2, 26), v(0, 0, -3.6), axisZ, "#AAB7B8", "Tungsten-alloy segment",
                "Swings with wrist motion to wind the mainspring.", v(0, 0, -0.9), massG = 4.0)
            p("caseback", "Caseback", "Case", Shape.CYLINDER, v(36, 1.5, 36), v(0, 0, -5.2), axisZ, "#B8BEC6", "Stainless steel, mineral glass window",
                "Seals the rear of the case.", v(0, 0, -1.3))
            p("crown", "Crown", "Case", Shape.CYLINDER, v(5.5, 3, 5.5), v(21.5, 0, 0), v(0, 0, 90), "#B8BEC6", "Stainless steel",
                "Sets the time and winds the watch by hand.", v(0.5, 0, 0))
        },
        flows = listOf(
            Flow("rotor", "barrel", "torque", "Self-winding"),
            Flow("crown", "barrel", "torque", "Manual winding"),
            Flow("barrel", "gear_train", "torque", "Stored energy"),
            Flow("gear_train", "escape_wheel", "torque", "Geared up ×3600"),
            Flow("escape_wheel", "pallet_fork", "force", "Impulse"),
            Flow("pallet_fork", "balance_wheel", "force", "Impulse / unlock"),
            Flow("gear_train", "minute_hand", "torque", "Motion works"),
            Flow("gear_train", "hour_hand", "torque", "12:1 reduction"),
        ),
        howItWorks = listOf(
            "Wrist movement swings the rotor, winding the mainspring inside the barrel.",
            "The barrel slowly turns, driving the going train of gears.",
            "The train is geared up so the escape wheel would spin freely — if nothing held it back.",
            "The pallet fork locks the escape wheel and releases one tooth per swing of the balance.",
            "Each release gives the balance a tiny push, keeping it oscillating at 4 Hz.",
            "Because the release rate is fixed, the hands advance at a steady, countable pace.",
        ),
        notes = listOf("Sample project – dimensions are typical values, not measured."),
    )

    val honeybee: Teardown = Teardown(
        subject = Subject(
            name = "Western honey bee (worker)",
            commonName = "Honey bee",
            category = Category.ANIMAL,
            summary = "A social insect whose workers forage for nectar and pollen. Its body has three segments — head, thorax and " +
                "abdomen — with powerful flight muscles packed into the thorax.",
            confidence = 0.9,
            funFacts = listOf(
                "A honey bee's wings beat about 230 times per second.",
                "Foragers visit 50–100 flowers on a single trip.",
                "Workers make beeswax from eight glands on the underside of the abdomen.",
            ),
        ),
        classification = Classification(
            system = "Linnaean taxonomy",
            ranks = listOf(
                Rank("Kingdom", "Animalia"), Rank("Phylum", "Arthropoda"), Rank("Class", "Insecta"),
                Rank("Order", "Hymenoptera"), Rank("Family", "Apidae"), Rank("Genus", "Apis"), Rank("Species", "Apis mellifera"),
            ),
        ),
        envelope = Envelope(14.0, 6.5, 5.0, MeasureSource.AI_ESTIMATE, 12.0),
        parts = parts {
            p("head", "Head capsule", "Exoskeleton", Shape.ELLIPSOID, v(2.0, 3.0, 3.4), v(-5.4, 0.5, 0), color = "#3B2F2F", material = "Chitin",
                function = "Houses the brain, eyes and mouthparts.", explode = v(-0.25, 0, 0), shell = true, wall = 0.12)
            p("brain", "Brain", "Nervous", Shape.ELLIPSOID, v(1.0, 0.9, 1.6), v(-5.3, 0.9, 0), color = "#F5B7B1", material = "Neural tissue",
                function = "About a million neurons that process vision, smell and navigation.", explode = v(-0.2, 0.25, 0))
            p("compound_eye", "Compound eye", "Sensory", Shape.ELLIPSOID, v(1.1, 2.2, 0.7), v(-5.5, 0.8, 1.5), color = "#1B1B1B", material = "~6,900 ommatidia",
                function = "Wide-angle, UV-sensitive vision.", explode = v(-0.25, 0.1, 0.3))
            p("antenna", "Antenna", "Sensory", Shape.CYLINDER, v(0.25, 3.4, 0.25), v(-6.3, 2.3, 0.5), v(0, 0, 40), "#4A3B2F", "Segmented chitin",
                "Smell, touch and air-flow sensing.", v(-0.3, 0.3, 0.1))
            p("mandible", "Mandibles", "Mouthparts", Shape.CONE, v(0.7, 1.0, 0.9), v(-6.2, -0.9, 0), v(0, 0, 160), "#5D4037", "Chitin",
                "Chew wax and handle pollen.", v(-0.3, -0.15, 0))
            p("proboscis", "Proboscis", "Mouthparts", Shape.CYLINDER, v(0.3, 2.4, 0.3), v(-6.0, -2.0, 0), v(0, 0, 200), "#6D4C41", "Chitin",
                "Tongue that laps up nectar.", v(-0.3, -0.3, 0))
            p("thorax", "Thorax", "Exoskeleton", Shape.ELLIPSOID, v(3.8, 3.4, 3.6), v(-2.0, 0.5, 0), color = "#5A4632", material = "Chitin with dense hair",
                function = "Locomotion centre carrying wings and legs.", explode = v(0, 0, 0), shell = true, wall = 0.15)
            p("flight_muscles", "Flight muscles", "Muscular", Shape.ELLIPSOID, v(3.0, 2.6, 2.8), v(-2.0, 0.5, 0), color = "#C0392B",
                material = "Asynchronous flight muscle", function = "Deform the thorax to drive the wings.", explode = v(0, 0, 0.35))
            p("forewing", "Forewing", "Flight", Shape.PLATE, v(8.8, 0.05, 3.0), v(1.0, 2.6, 1.5), v(0, -10, 6), "#D6EAF8", "Veined chitin membrane",
                "Main lift surface.", v(0.1, 0.45, 0.25), specs = listOf(s("Beat rate", "230", "Hz")))
            p("hindwing", "Hindwing", "Flight", Shape.PLATE, v(6.4, 0.05, 2.0), v(1.0, 2.3, -1.4), v(0, 10, 4), "#D6EAF8", "Veined chitin membrane",
                "Hooks onto the forewing (hamuli) in flight.", v(0.1, 0.4, -0.25))
            p("foreleg", "Foreleg", "Locomotion", Shape.CYLINDER, v(0.35, 5.0, 0.35), v(-3.0, -1.6, 1.0), v(0, 0, 20), "#4E342E", "Chitin",
                "Walking; carries the antenna cleaner.", v(-0.1, -0.3, 0.2))
            p("midleg", "Middle leg", "Locomotion", Shape.CYLINDER, v(0.35, 5.0, 0.35), v(-1.9, -1.7, 1.3), color = "#4E342E", material = "Chitin",
                function = "Walking and pollen handling.", explode = v(0, -0.35, 0.25))
            p("hindleg", "Hind leg (corbicula)", "Locomotion", Shape.CYLINDER, v(0.45, 5.6, 0.45), v(-0.6, -1.6, 1.1), v(0, 0, -25), "#4E342E", "Chitin",
                "Carries the pollen basket.", v(0.1, -0.35, 0.2), specs = listOf(s("Pollen load", "≈15", "mg")))
            p("abdomen", "Abdomen", "Exoskeleton", Shape.ELLIPSOID, v(6.0, 3.6, 3.6), v(3.0, -0.2, 0), color = "#C99A2E", material = "Banded chitin plates",
                function = "Holds digestive, circulatory and gland organs.", explode = v(0.15, 0, 0), shell = true, wall = 0.15)
            p("crop", "Honey stomach (crop)", "Digestive", Shape.ELLIPSOID, v(1.6, 1.4, 1.4), v(1.0, 0.1, 0), color = "#F4D03F", material = "Expandable sac",
                function = "Carries up to ~40 mg of nectar home.", explode = v(0, 0.2, 0.35))
            p("midgut", "Midgut", "Digestive", Shape.CAPSULE, v(0.9, 3.0, 0.9), v(2.9, -0.2, 0), v(0, 0, 90), "#E59866", "Epithelial tissue",
                "Digests pollen and absorbs nutrients.", v(0.15, 0, 0.4))
            p("heart", "Dorsal vessel (heart)", "Circulatory", Shape.CYLINDER, v(0.3, 7.0, 0.3), v(1.6, 1.2, 0), v(0, 0, 90), "#E74C3C", "Muscular tube",
                "Pumps hemolymph forward to the head.", v(0, 0.5, 0))
            p("nerve_cord", "Ventral nerve cord", "Nervous", Shape.CYLINDER, v(0.2, 8.0, 0.2), v(0.6, -1.1, 0), v(0, 0, 90), "#FADBD8", "Neural tissue",
                "Relays signals to legs, wings and organs.", v(0, -0.45, 0))
            p("wax_glands", "Wax glands", "Glands", Shape.PLATE, v(2.4, 0.3, 2.2), v(3.4, -1.6, 0), color = "#FCF3CF", material = "Glandular tissue",
                function = "Secrete wax flakes for comb building.", explode = v(0.1, -0.6, 0))
            p("sting", "Sting", "Defense", Shape.CONE, v(0.4, 2.0, 0.4), v(6.4, -0.4, 0), v(0, 0, -90), "#7B241C", "Barbed chitin",
                "Defence; barbs anchor it in skin.", v(0.4, 0, 0))
        },
        flows = listOf(
            Flow("proboscis", "crop", "nutrient", "Nectar"),
            Flow("crop", "midgut", "nutrient", "Food"),
            Flow("heart", "flight_muscles", "blood", "Hemolymph"),
            Flow("antenna", "brain", "nerve", "Scent"),
            Flow("compound_eye", "brain", "nerve", "Vision"),
            Flow("brain", "nerve_cord", "nerve", "Motor commands"),
            Flow("nerve_cord", "flight_muscles", "nerve", "Activation"),
            Flow("flight_muscles", "forewing", "force", "Wing stroke"),
        ),
        howItWorks = listOf(
            "Antennae and compound eyes guide the bee to flowers and back to the hive.",
            "The proboscis laps nectar into the honey stomach, separate from the digestive gut.",
            "Flight muscles don't move the wings directly — they flex the thorax, which snaps the wings up and down.",
            "Pollen is packed into the baskets on the hind legs for the trip home.",
            "The open circulatory system pumps hemolymph forward through the dorsal vessel.",
        ),
        notes = listOf("Sample project – anatomy simplified to primitive shapes."),
    )

    val sunflower: Teardown = Teardown(
        subject = Subject(
            name = "Common sunflower (flower head and upper stem)",
            commonName = "Sunflower",
            category = Category.PLANT,
            summary = "What looks like one flower is a composite head of up to 2,000 tiny florets. Ray florets form the petals; " +
                "disc florets in the centre develop into seeds arranged in Fibonacci spirals.",
            confidence = 0.92,
            funFacts = listOf(
                "Seed spirals typically come in neighbouring Fibonacci numbers such as 34 and 55.",
                "Young sunflowers track the sun east to west each day; mature heads face east.",
                "A large head can hold over 1,000 seeds.",
            ),
        ),
        classification = Classification(
            system = "Linnaean taxonomy",
            ranks = listOf(
                Rank("Kingdom", "Plantae"), Rank("Clade", "Angiosperms"), Rank("Clade", "Eudicots"),
                Rank("Order", "Asterales"), Rank("Family", "Asteraceae"), Rank("Genus", "Helianthus"), Rank("Species", "Helianthus annuus"),
            ),
        ),
        envelope = Envelope(270.0, 460.0, 130.0, MeasureSource.AI_ESTIMATE, 15.0),
        parts = parts {
            val axisZ = v(90, 0, 0)
            p("ray_florets", "Ray florets (petals)", "Inflorescence", Shape.TORUS, v(260, 14, 260), v(0, 95, 6), axisZ, "#F4C20D", "Sterile florets",
                "Attract pollinators.", v(0, 0, 0.25))
            p("disc_florets", "Disc florets", "Inflorescence", Shape.CYLINDER, v(140, 18, 140), v(0, 95, 22), axisZ, "#5D3A1A", "Fertile florets",
                "Each produces pollen and one seed.", v(0, 0, 0.5), specs = listOf(s("Florets", "≈1,500")))
            p("achenes", "Seed layer (achenes)", "Inflorescence", Shape.CYLINDER, v(130, 14, 130), v(0, 95, 6), axisZ, "#2E2E2E", "Achenes",
                "Seeds packed in Fibonacci spirals.", v(0, 0, 0.1), specs = listOf(s("Spiral counts", "34 / 55")))
            p("receptacle", "Receptacle", "Receptacle", Shape.CYLINDER, v(150, 24, 150), v(0, 95, -12), axisZ, "#8DB255", "Spongy parenchyma",
                "Fleshy base that holds all the florets.", v(0, 0, -0.1))
            p("phyllaries", "Phyllaries (bracts)", "Receptacle", Shape.TORUS, v(170, 14, 170), v(0, 95, -24), axisZ, "#4F7942", "Leaf-like bracts",
                "Protect the developing head.", v(0, 0, -0.3))
            p("stem", "Stem (epidermis & cortex)", "Stem", Shape.CYLINDER, v(28, 300, 28), v(0, -80, -20), color = "#6B8E23", material = "Epidermis, collenchyma, cortex",
                function = "Supports the head and transports water and sugars.", explode = v(0, -0.15, 0), shell = true, wall = 4.0)
            p("vascular_bundles", "Vascular bundles", "Vascular tissue", Shape.CYLINDER, v(19, 300, 19), v(0, -80, -20), color = "#A9CCE3",
                material = "Xylem + phloem ring", function = "Xylem lifts water; phloem moves sugars.", explode = v(0.2, -0.15, 0))
            p("pith", "Pith", "Ground tissue", Shape.CYLINDER, v(11, 300, 11), v(0, -80, -20), color = "#F8F9F9", material = "Parenchyma",
                function = "Stores water and nutrients.", explode = v(0.35, -0.15, 0))
            p("leaf_left", "Leaf", "Leaves", Shape.PLATE, v(150, 2, 100), v(-62, -130, 0), v(0, 0, 25), "#3E8E41", "Mesophyll with stomata",
                "Photosynthesis.", v(-0.35, 0, 0))
            p("leaf_right", "Leaf", "Leaves", Shape.PLATE, v(150, 2, 100), v(62, -185, 0), v(0, 0, -25), "#3E8E41", "Mesophyll with stomata",
                "Photosynthesis.", v(0.35, 0, 0))
        },
        flows = listOf(
            Flow("vascular_bundles", "leaf_left", "water", "Xylem"),
            Flow("leaf_left", "vascular_bundles", "sugar", "Phloem"),
            Flow("vascular_bundles", "receptacle", "sugar", "To seeds"),
            Flow("receptacle", "disc_florets", "nutrient", "Feeds florets"),
        ),
        howItWorks = listOf(
            "Leaves photosynthesise, making sugars from light, water and CO₂.",
            "Phloem in the vascular bundles carries sugars up to the developing head.",
            "Xylem pulls water up from the roots as leaves transpire.",
            "Ray florets attract bees; disc florets open from the rim inward over several days.",
            "Pollinated disc florets each mature into one achene (seed).",
        ),
        notes = listOf("Sample project – stem segment only; full plants reach 1.5–3 m."),
    )

    val scooter: Teardown = Teardown(
        subject = Subject(
            name = "Electric kick scooter",
            commonName = "E-scooter",
            category = Category.VEHICLE,
            summary = "A folding personal vehicle: a lithium-ion pack in the deck feeds a controller that drives a brushless hub " +
                "motor in the rear wheel, with a thumb throttle and electronic plus mechanical braking.",
            confidence = 0.84,
            funFacts = listOf(
                "Hub motors have no chain — the wheel itself is the motor's rotating outer shell.",
                "Regenerative braking turns the motor into a generator to top up the battery.",
            ),
        ),
        classification = Classification(
            system = "Product taxonomy",
            ranks = listOf(
                Rank("Segment", "Vehicles"), Rank("Family", "Personal light electric vehicles"),
                Rank("Class", "Kick scooters"), Rank("Commodity", "Electric kick scooter"),
            ),
        ),
        envelope = Envelope(1100.0, 1150.0, 430.0, MeasureSource.AI_ESTIMATE, 10.0),
        parts = parts {
            val axisZ = v(90, 0, 0)
            p("deck", "Deck", "Chassis", Shape.BOX, v(560, 40, 150), v(0, -470, 0), color = "#2C3E50", material = "6061 aluminium extrusion",
                function = "Stands the rider and houses the battery.", shell = true, wall = 3.0, massG = 3200.0)
            p("battery", "Battery pack", "Power", Shape.BOX, v(420, 28, 120), v(40, -470, 0), color = "#27AE60", material = "Li-ion 18650 cells (10S3P)",
                function = "Stores energy.", explode = v(0, -0.25, 0),
                specs = listOf(s("Voltage", "36", "V"), s("Capacity", "10", "Ah"), s("Energy", "360", "Wh")), massG = 2400.0)
            p("controller", "Motor controller", "Electronics", Shape.BOX, v(130, 20, 70), v(-210, -470, 0), color = "#8E44AD", material = "PCB with MOSFETs",
                function = "Converts battery DC into 3-phase drive for the motor.", explode = v(-0.1, -0.3, 0), specs = listOf(s("Max current", "15", "A")))
            p("stem", "Steering stem", "Chassis", Shape.CYLINDER, v(35, 1000, 35), v(-455, 40, 0), v(0, 0, -8), "#95A5A6", "Aluminium tube",
                function = "Connects handlebar to fork; folds for carrying.", explode = v(-0.2, 0.1, 0))
            p("fold_latch", "Folding mechanism", "Chassis", Shape.BOX, v(70, 80, 60), v(-470, -410, 0), color = "#34495E", material = "Forged aluminium",
                function = "Locks the stem upright or folded.", explode = v(-0.3, 0, 0.2))
            p("handlebar", "Handlebar", "Controls", Shape.CYLINDER, v(25, 430, 25), v(-385, 545, 0), axisZ, "#7F8C8D", "Aluminium",
                function = "Steering and controls.", explode = v(-0.1, 0.3, 0))
            p("display", "Display & throttle", "Controls", Shape.BOX, v(80, 18, 60), v(-385, 562, 0), color = "#111111", material = "ABS housing, LCD",
                function = "Speed/battery readout and thumb throttle.", explode = v(0, 0.45, 0))
            p("headlight", "Headlight", "Lighting", Shape.CYLINDER, v(50, 30, 50), v(-505, 330, 0), v(0, 0, 90), "#F7DC6F", "LED + lens",
                function = "Lights the path.", explode = v(-0.35, 0, 0))
            p("front_tire", "Front tyre", "Wheels", Shape.TORUS, v(216, 50, 216), v(-440, -467, 0), axisZ, "#1C1C1C", "Pneumatic rubber",
                function = "Grip and comfort.", explode = v(-0.35, -0.1, 0), specs = listOf(s("Size", "8.5", "in")))
            p("front_hub", "Front hub & disc brake", "Braking", Shape.CYLINDER, v(120, 45, 120), v(-440, -467, 0), axisZ, "#BDC3C7", "Steel rotor",
                function = "Mechanical braking.", explode = v(-0.35, -0.1, 0.4))
            p("rear_tire", "Rear tyre", "Wheels", Shape.TORUS, v(216, 50, 216), v(440, -467, 0), axisZ, "#1C1C1C", "Pneumatic rubber",
                function = "Grip and comfort.", explode = v(0.35, -0.1, 0))
            p("hub_motor", "Hub motor", "Drive", Shape.CYLINDER, v(130, 50, 130), v(440, -467, 0), axisZ, "#34495E", "BLDC stator + magnets",
                function = "Drives the rear wheel directly; regenerates when braking.", explode = v(0.35, -0.1, 0.4),
                specs = listOf(s("Rated power", "350", "W"), s("Top speed", "25", "km/h")), massG = 2900.0)
            p("fender", "Rear fender & brake", "Chassis", Shape.PLATE, v(240, 4, 70), v(430, -350, 0), color = "#2C3E50", material = "Steel",
                function = "Splash guard and foot brake.", explode = v(0.3, 0.25, 0))
            p("kickstand", "Kickstand", "Chassis", Shape.CYLINDER, v(12, 160, 12), v(120, -530, -80), v(0, 0, 60), "#7F8C8D", "Steel",
                function = "Holds the scooter upright.", explode = v(0, -0.2, -0.3))
        },
        flows = listOf(
            Flow("battery", "controller", "power", "36 V DC"),
            Flow("display", "controller", "signal", "Throttle"),
            Flow("controller", "hub_motor", "power", "3-phase AC"),
            Flow("hub_motor", "rear_tire", "torque", "Direct drive"),
            Flow("hub_motor", "battery", "power", "Regen braking"),
            Flow("battery", "headlight", "power", "Lighting"),
        ),
        howItWorks = listOf(
            "The battery in the deck supplies 36 V DC.",
            "Pressing the throttle sends a signal to the controller.",
            "The controller switches MOSFETs to create a rotating 3-phase field.",
            "Magnets in the hub motor's outer shell chase that field, turning the rear wheel.",
            "On braking, the motor runs as a generator and feeds energy back to the battery.",
        ),
        notes = listOf("Sample project – representative commuter scooter, not a specific model."),
    )

    val all: List<Teardown> = listOf(watch, honeybee, sunflower, scooter)
}
