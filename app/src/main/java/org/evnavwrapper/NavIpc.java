package org.evnavwrapper;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

/**
 * Minimal wire-compatible AIDL helpers for interoperating with an installed copy of
 * com.olaelectric.olaevnavigation (v5.0.1). Avoids proprietary AARs or modifying the target APK.
 */
final class NavIpc {
    static final String NAV_PACKAGE = "com.olaelectric.olaevnavigation";
    static final String NAV_SERVICE_CLASS = "com.olaelectric.navigation.service.NavigationService";
    static final String NAV_SERVICE_ACTION = "com.olaelectric.NavigationService";

    private static final String DESC_NAV_SERVICE = "com.olaelectric.navigationservice.INavigationService";
    private static final String DESC_BTN_CALLBACKS = "com.olaelectric.navigationservice.BtnCallbacks";
    private static final String DESC_SET_FRAGMENT_CB = "com.olaelectric.navigationservice.ISetFragmentCallback";

    // INavigationService transaction IDs (matching NavigationService v5.0.1)
    private static final int TX_SET_DESTINATION_FRAGMENT = 3;
    private static final int TX_SET_THEME = 9;
    private static final int TX_SET_BTN_CALLBACK = 14;

    // DestinationFragment parcelable enum ordinals (GEOFENCE=4 and TPMS=7 intentionally omitted)
    static final int DEST_SEARCH = 0;
    static final int DEST_RECENTS = 1;
    static final int DEST_SAVED = 2;
    static final int DEST_RECEIVED = 3;
    static final int DEST_HYPERCHARGER = 5;
    static final int DEST_FREE_ROAM = 6;

    // Theme parcelable enum ordinals
    static final int THEME_LIGHT = 0;
    static final int THEME_DARK = 1;

    private NavIpc() {}

    static void setBtnCallback(IBinder remote, IBinder callback) throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_NAV_SERVICE);
            data.writeStrongBinder(callback);
            remote.transact(TX_SET_BTN_CALLBACK, data, reply, 0);
            reply.readException();
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    static void setTheme(IBinder remote, boolean isDark) throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_NAV_SERVICE);
            data.writeInt(1);
            data.writeInt(isDark ? THEME_DARK : THEME_LIGHT);
            remote.transact(TX_SET_THEME, data, reply, 0);
            reply.readException();
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    static void setDestinationFragment(IBinder remote, int destinationOrdinal, IBinder callback)
            throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_NAV_SERVICE);
            data.writeInt(1);
            data.writeInt(destinationOrdinal);
            data.writeStrongBinder(callback);
            remote.transact(TX_SET_DESTINATION_FRAGMENT, data, reply, 0);
            reply.readException();
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    static final class BtnCallbacksStub extends Binder {
        interface Listener {
            void onExitClicked();
            void onHomeClicked();
        }

        private final Listener listener;

        BtnCallbacksStub(Listener listener) {
            this.listener = listener;
            attachInterface(null, DESC_BTN_CALLBACKS);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            switch (code) {
                case INTERFACE_TRANSACTION:
                    reply.writeString(DESC_BTN_CALLBACKS);
                    return true;
                case 1: // onExitBtnClicked
                    data.enforceInterface(DESC_BTN_CALLBACKS);
                    listener.onExitClicked();
                    reply.writeNoException();
                    return true;
                case 2: // onChooseContactBtnClicked(long)
                    data.enforceInterface(DESC_BTN_CALLBACKS);
                    data.readLong();
                    reply.writeNoException();
                    return true;
                case 3: // onStopSharingBtnClikced
                    data.enforceInterface(DESC_BTN_CALLBACKS);
                    reply.writeNoException();
                    return true;
                case 4: // onHomeBtnClicked
                    data.enforceInterface(DESC_BTN_CALLBACKS);
                    listener.onHomeClicked();
                    reply.writeNoException();
                    return true;
                default:
                    return super.onTransact(code, data, reply, flags);
            }
        }
    }

    static final class SetFragmentCallbackStub extends Binder {
        interface Listener {
            void onSuccess();
            void onFailure();
        }

        private final Listener listener;

        SetFragmentCallbackStub(Listener listener) {
            this.listener = listener;
            attachInterface(null, DESC_SET_FRAGMENT_CB);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            switch (code) {
                case INTERFACE_TRANSACTION:
                    reply.writeString(DESC_SET_FRAGMENT_CB);
                    return true;
                case 1: // onSucess
                    data.enforceInterface(DESC_SET_FRAGMENT_CB);
                    listener.onSuccess();
                    reply.writeNoException();
                    return true;
                case 2: // onFailure
                    data.enforceInterface(DESC_SET_FRAGMENT_CB);
                    listener.onFailure();
                    reply.writeNoException();
                    return true;
                default:
                    return super.onTransact(code, data, reply, flags);
            }
        }
    }
}
