package de.thonktank.autosecretary.presentation.secretary;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.viewmodel.CreationExtras;
import de.thonktank.autosecretary.AppContainer;

/** Retains the history window across configuration changes. Turns outlive this window. */
public final class SecretaryViewModel extends ViewModel {
    final SecretaryConversation conversation;

    public SecretaryViewModel(SecretaryConversation conversation) {
        this.conversation = conversation;
        conversation.openWindow();
    }

    @Override protected void onCleared() {
        conversation.closeWindow();
    }

    public static final class Factory implements ViewModelProvider.Factory {
        private final AppContainer container;
        public Factory(AppContainer container) { this.container = container; }

        @NonNull @Override @SuppressWarnings("unchecked")
        public <T extends ViewModel> T create(@NonNull Class<T> modelClass,
                                              @NonNull CreationExtras extras) {
            if (!modelClass.isAssignableFrom(SecretaryViewModel.class))
                throw new IllegalArgumentException("Unsupported ViewModel " + modelClass);
            return (T) new SecretaryViewModel(container.secretary());
        }
    }
}
