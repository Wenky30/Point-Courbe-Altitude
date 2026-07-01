package org.elge.spaceup;

import javafx.application.Application;
import org.elge.spaceup.ui.TcgUi;

public class Main {
    public static void main(String[] args) {
        // Point d'entrée unique
        System.out.println("Lancement de Topographic Contour Generator...");
        Application.launch(TcgUi.class, args);
    }
}