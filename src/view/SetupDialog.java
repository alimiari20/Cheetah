package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

import model.Difficulty;
import model.PlayerColor;
import model.AiLevel;


/** Returns configuration only; no model mutations happen inside a dialog. */
public final class SetupDialog {
    static final String NEEDS_HUMAN = "Choose Player for at least one seat.";

    /** @param cheetah the team mode: everyone plays together against the cheetah */
    public record Config(Difficulty difficulty, List<String> players, List<PlayerColor> colors, List<AiLevel> controls,
                         boolean cheetah, Map<PlayerColor,model.PlayerProfile> profiles) {
        public Config(Difficulty difficulty,List<String> players,List<PlayerColor> colors,List<AiLevel> controls,
                      boolean cheetah) {
            this(difficulty,players,colors,controls,cheetah,Map.of());
        }
        public Config {
            profiles = cheetah ? Map.of() : Map.copyOf(profiles);
            if (profiles.values().stream().map(model.PlayerProfile::id).distinct().count()!=profiles.size())
                throw new IllegalArgumentException("Duplicate profile");
            players = List.copyOf(players); colors = List.copyOf(colors);
            controls = List.copyOf(controls);
            for (var seat : profiles.entrySet()) {
                int i = colors.indexOf(seat.getKey());
                if (i<0 || i>=controls.size() || i>=players.size()
                        || controls.get(i).automated() || !players.get(i).equals(seat.getValue().name()))
                    throw new IllegalArgumentException("Invalid profile seat");
            }

            if(players.size()!=colors.size() || players.size()!=controls.size() || players.size()<2 || players.size()>4 ||
                  new HashSet<>(colors).size()!=colors.size())
                throw new IllegalArgumentException("Choose 2–4 players with distinct colors.");
            if(!controls.contains(AiLevel.HUMAN))
                throw new IllegalArgumentException(NEEDS_HUMAN); // computer players only fill the other seats
        }

        public Config(Difficulty difficulty,List<String> players,List<PlayerColor> colors,List<AiLevel> controls) {
            this(difficulty,players,colors,controls,false);
        }
        public Config(Difficulty difficulty,List<String> players,List<PlayerColor> colors) {
            this(difficulty,players,colors,Collections.nCopies(players.size(),AiLevel.HUMAN));
        }
        public Config(Difficulty difficulty,List<String> players) {
            this(difficulty,players,Arrays.asList(PlayerColor.values()).subList(0,players.size()));
        }
    }
    private SetupDialog() {}

    public static Config show(JFrame owner) {
        JComboBox<Difficulty> difficulty = new JComboBox<>(Difficulty.values());
        Messages.renderCombo(difficulty);
        difficulty.setSelectedItem(Difficulty.EASY);
        JComboBox<Integer> count = new JComboBox<>(new Integer[]{2,3,4});
        JTextField[] names = new JTextField[4];
        JPanel fields = new JPanel(new GridBagLayout());
        Theme.background(fields,SURFACE);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(7,7,7,7);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.gridy = 0; g.gridx = 0; g.weightx = 0;
        fields.add(Theme.label("DIFFICULTY",12,Font.BOLD,MUTED),g);
        g.gridx = 1;g.weightx=1; fields.add(difficulty,g);
        g.gridy++;g.gridx=0;g.weightx=0;
        fields.add(Theme.label("PLAYERS",12,Font.BOLD,MUTED),g);
        g.gridx=1;g.weightx=1;fields.add(count,g);
        String[] defaults={"Player 1","Player 2","Player 3","Player 4"};
        for(int i=0;i<4;i++) {
            g.gridy++;g.gridx=0;g.weightx=0;
            fields.add(Theme.label("Player "+(i+1),12,Font.PLAIN,TEXT),g);
            names[i] = new JTextField(defaults[i],18);
            names[i].setFont(Theme.font(14,Font.PLAIN));
            g.gridx=1;g.weightx=1;fields.add(names[i],g);
        }
        Runnable refresh = () -> {
            int n=(Integer)count.getSelectedItem();
            for(int i=0;i<4;i++) names[i].setEnabled(i<n);
        };
        count.addActionListener(e->refresh.run());
        refresh.run();
        JPanel outer = new JPanel(new BorderLayout(0,12));
        Theme.background(outer,SURFACE);
        outer.setBorder(new EmptyBorder(12,12,12,12));
        outer.add(Theme.label("START A NEW MATCH",20,Font.BOLD,TEXT),BorderLayout.NORTH);
        outer.add(fields,BorderLayout.CENTER);
        int result=Dialogs.showConfirmDialog(owner,outer,"Cheetah Ludo · Setup",
                JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE);
        if(result!=JOptionPane.OK_OPTION) return null;
        int n=(Integer)count.getSelectedItem();
        List<String> players=new ArrayList<>();
        for(int i=0;i<n;i++) {
            String name=names[i].getText().trim();
            players.add(name.isEmpty() ? defaults[i] : name);
        }
        return new Config((Difficulty)difficulty.getSelectedItem(),players);
    }
}
