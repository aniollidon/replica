package cat.replicapp;

import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

public class ScriptTest {
    public static void main(String[] args) throws Exception {
        String example = "Una acotació.\n\nPRIMER-CN: Primera.\n"
                + "El personatge s'aixeca.\nSISÉ: Segona. (Seu.)\n"
                + "TERCER-CN I PRIMER-CN: Compartida.\n";
        List<Script.Line> lines = Script.read(new StringReader(example));
        check(lines.size() == 5, "Les acotacions es mostren i les línies buides s'ometen");
        check(lines.get(1).sourceLine == 3, "Es conserva el número de línia del guió d'origen");
        check(lines.get(0).isStageDirection(), "La primera línia és una acotació");
        check(lines.get(0).text.equals("Una acotació."), "Es conserva el text de l'acotació");
        check(!lines.get(0).belongsTo(""), "Una acotació no pertany a cap personatge");
        check(lines.get(2).isStageDirection(), "L'acotació intermèdia es manté en ordre");
        check(lines.get(3).text.equals("Segona. (Seu.)"), "Es conserva l'acotació en línia");
        check(lines.get(4).belongsTo("PRIMER-CN"), "La rèplica compartida pertany al primer");
        check(lines.get(4).belongsTo("TERCER-CN"), "La rèplica compartida pertany al tercer");
        check(!lines.get(4).belongsTo("SEGON-CN"), "La rèplica no pertany a altres personatges");
        check(Script.roles(lines).size() == 3, "Els personatges compartits se separen");
        check(Script.migrateDialogueIndex(lines, 0) == 1, "Es conserva la primera rèplica desada");
        check(Script.migrateDialogueIndex(lines, 1) == 3, "Es conserva la posició entre acotacions");
        check(Script.migrateDialogueIndex(lines, 99) == 4, "La posició antiga es limita a l'última rèplica");

        try {
            Script.read(new StringReader("\n \n"));
            throw new AssertionError("Un guió buit ha de produir un error");
        } catch (java.io.IOException expected) {
            // Expected.
        }
        List<Script.Line> directionsOnly = Script.read(new StringReader("Només una acotació."));
        check(Script.roles(directionsOnly).isEmpty(), "Les acotacions no creen personatges");
        check(Script.migrateDialogueIndex(directionsOnly, 0) == 0, "Migració sense rèpliques");

        List<Script.Line> directed = Script.read(new StringReader("SANTI (a MARTA): Deixa-la parlar."));
        check(directed.get(0).speaker.equals("SANTI"), "L'acotació del personatge no forma part del nom");
        check(directed.get(0).text.equals("(a MARTA) Deixa-la parlar."), "L'acotació passa al text");
        check(Script.roles(directed).equals(java.util.Arrays.asList("SANTI")), "Només hi ha el personatge");

        try (java.io.Reader reader = Files.newBufferedReader(Paths.get(args[0]), StandardCharsets.UTF_8)) {
            List<Script.Line> actual = Script.read(reader);
            check(actual.get(0).isStageDirection(), "El guió comença amb una acotació");
            check(actual.get(0).text.startsWith("Un bosc vell"), "Es mostra el primer paràgraf");
            check(actual.get(1).text.equals("No torna, encara?"), "Primera rèplica");
        }
        System.out.println("ScriptTest: OK");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
