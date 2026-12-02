package com.lorrey.proteinguardian;

import android.os.Bundle;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import com.lorrey.proteinguardian.databinding.FragmentPageBinding;

public final class GuardianPageFragment extends Fragment {
    public GuardianPageFragment() { super(R.layout.fragment_page); }

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        super.onViewCreated(view, state);
        ((MainActivity) requireActivity()).attachPage(FragmentPageBinding.bind(view));
    }
}
